use std::{
    ffi::CString,
    fs::{File, OpenOptions},
    io,
    os::{
        fd::AsRawFd,
        unix::{ffi::OsStrExt, fs::OpenOptionsExt, process::CommandExt},
    },
    path::Path,
    process::Command,
};

pub(crate) fn local_timestamp() -> String {
    // SAFETY: a null output pointer requests the current time as the return value only.
    let now = unsafe { libc::time(std::ptr::null_mut()) };
    if now == -1 {
        return TIMESTAMP_FALLBACK.into();
    }
    #[allow(clippy::unnecessary_cast)]
    let unix_secs = now as i64;
    #[cfg(any(target_os = "linux", test))]
    {
        if let Some(offset) = crate::tz::local_offset_secs(unix_secs) {
            return format_timestamp_with_offset(unix_secs, offset);
        }
    }
    format_timestamp(unix_secs, false)
}

const TIMESTAMP_FALLBACK: &str = "1970/01/01 00:00:00";

#[cfg(any(target_os = "linux", test))]
pub(crate) fn format_timestamp_with_offset(unix_secs: i64, offset_secs: i32) -> String {
    format_timestamp(unix_secs.saturating_add(i64::from(offset_secs)), true)
}

fn format_timestamp(unix_secs: i64, utc: bool) -> String {
    use std::mem::MaybeUninit;

    let timestamp = unix_secs as _;
    #[allow(clippy::unnecessary_cast)]
    if timestamp as i64 != unix_secs {
        return TIMESTAMP_FALLBACK.into();
    }

    let mut local = MaybeUninit::<libc::tm>::uninit();
    // SAFETY: timestamp is initialized and local provides writable storage for the result.
    let result = unsafe {
        if utc {
            libc::gmtime_r(&timestamp, local.as_mut_ptr())
        } else {
            libc::localtime_r(&timestamp, local.as_mut_ptr())
        }
    };
    if result.is_null() {
        return TIMESTAMP_FALLBACK.into();
    }
    // SAFETY: a non-null result means the conversion initialized local.
    let local = unsafe { local.assume_init() };
    format!(
        "{:04}/{:02}/{:02} {:02}:{:02}:{:02}",
        i64::from(local.tm_year) + 1900,
        local.tm_mon + 1,
        local.tm_mday,
        local.tm_hour,
        local.tm_min,
        local.tm_sec
    )
}

pub(crate) fn private_umask() {
    // SAFETY: umask takes a mode value and is called at process startup.
    unsafe { libc::umask(0o077) };
}

pub(crate) fn lock(path: &Path, nonblocking: bool) -> io::Result<File> {
    let file = OpenOptions::new()
        .append(true)
        .create(true)
        .mode(0o600)
        .custom_flags(libc::O_CLOEXEC)
        .open(path)?;
    let flags = libc::LOCK_EX | if nonblocking { libc::LOCK_NB } else { 0 };
    loop {
        // SAFETY: file owns a live descriptor and flags are valid flock options.
        if unsafe { libc::flock(file.as_raw_fd(), flags) } == 0 {
            return Ok(file);
        }
        let error = io::Error::last_os_error();
        if error.kind() != io::ErrorKind::Interrupted {
            return Err(error);
        }
    }
}

pub(crate) fn executable(path: &Path) -> bool {
    accessible(path, libc::X_OK)
}

pub(crate) fn accessible(path: &Path, mode: libc::c_int) -> bool {
    CString::new(path.as_os_str().as_bytes()).is_ok_and(|path| {
        // SAFETY: path is a live NUL-terminated C string and callers pass access mode bits.
        unsafe { libc::access(path.as_ptr(), mode) == 0 }
    })
}

pub(crate) fn is_root() -> bool {
    // SAFETY: geteuid has no arguments or preconditions.
    unsafe { libc::geteuid() == 0 }
}

pub(crate) fn detach(cmd: &mut Command) {
    // SAFETY: setsid is async-signal-safe; the closure only uses it and returns its result.
    unsafe {
        cmd.pre_exec(|| {
            if libc::setsid() == -1 {
                Err(io::Error::last_os_error())
            } else {
                Ok(())
            }
        });
    }
}

pub(crate) fn signal(pid: i32, sig: libc::c_int) {
    debug_assert!(pid > 0);
    // SAFETY: pid is a positive, validated process ID and sig is a standard signal.
    unsafe { libc::kill(pid, sig) };
}

#[cfg(target_os = "linux")]
pub(crate) mod linux {
    use super::*;
    use std::{
        os::fd::{BorrowedFd, FromRawFd, OwnedFd, RawFd},
        sync::{
            OnceLock,
            atomic::{AtomicBool, AtomicI32, Ordering},
        },
    };

    static TERMINATED: AtomicBool = AtomicBool::new(false);
    static SIGNAL_WRITE: AtomicI32 = AtomicI32::new(-1);
    static SIGNAL_PIPE: OnceLock<(OwnedFd, OwnedFd)> = OnceLock::new();

    extern "C" fn terminate(_: libc::c_int) {
        TERMINATED.store(true, Ordering::Relaxed);
        let fd = SIGNAL_WRITE.load(Ordering::Relaxed);
        let byte = 1_u8;
        // SAFETY: the pipe descriptor lives until process exit; write is async-signal-safe.
        // Preserve errno in case the handler interrupted a failing syscall.
        unsafe {
            let errno = libc::__errno_location();
            let saved = *errno;
            libc::write(fd, (&raw const byte).cast(), 1);
            *errno = saved;
        }
    }

    pub(crate) fn terminated() -> bool {
        TERMINATED.load(Ordering::Relaxed)
    }

    pub(crate) fn signal_pipe() -> io::Result<&'static OwnedFd> {
        let mut fds = [-1, -1];
        // SAFETY: fds has storage for the two descriptors pipe2 returns.
        if unsafe { libc::pipe2(fds.as_mut_ptr(), libc::O_CLOEXEC | libc::O_NONBLOCK) } == -1 {
            return Err(io::Error::last_os_error());
        }
        // SAFETY: pipe2 succeeded and returned two distinct owned descriptors.
        let pair = unsafe { (OwnedFd::from_raw_fd(fds[0]), OwnedFd::from_raw_fd(fds[1])) };
        SIGNAL_PIPE
            .set(pair)
            .map_err(|_| io::Error::other("Signal pipe already installed"))?;
        let pair = SIGNAL_PIPE.get().expect("installed signal pipe");
        SIGNAL_WRITE.store(pair.1.as_raw_fd(), Ordering::Relaxed);
        // SAFETY: a zeroed sigaction is valid; the mask is explicitly initialized below.
        let mut action: libc::sigaction = unsafe { std::mem::zeroed() };
        action.sa_sigaction = terminate as *const () as usize;
        // SAFETY: action contains a valid handler; the old disposition is unused.
        unsafe {
            libc::sigemptyset(&mut action.sa_mask);
            for sig in [libc::SIGTERM, libc::SIGINT] {
                if libc::sigaction(sig, &action, std::ptr::null_mut()) == -1 {
                    return Err(io::Error::last_os_error());
                }
            }
        }
        Ok(&pair.0)
    }

    pub(crate) fn inotify(path: &Path, extra_events: u32) -> io::Result<File> {
        let path = CString::new(path.as_os_str().as_bytes())?;
        // SAFETY: both flags are valid inotify_init1 options.
        let fd = unsafe { libc::inotify_init1(libc::IN_CLOEXEC | libc::IN_NONBLOCK) };
        if fd == -1 {
            return Err(io::Error::last_os_error());
        }
        // SAFETY: the descriptor is newly owned by this call.
        let file = unsafe { File::from_raw_fd(fd) };
        let mask = libc::IN_CREATE
            | libc::IN_DELETE
            | libc::IN_MOVED_TO
            | libc::IN_MOVED_FROM
            | extra_events;
        // SAFETY: fd stays open and path is a live NUL-terminated C string.
        if unsafe { libc::inotify_add_watch(fd, path.as_ptr(), mask | libc::IN_ONLYDIR) } == -1 {
            return Err(io::Error::last_os_error());
        }
        Ok(file)
    }

    pub(crate) fn pidfd_open(pid: libc::pid_t) -> io::Result<OwnedFd> {
        // SAFETY: pidfd_open takes a process ID and zero flags, and returns a CLOEXEC fd.
        let fd = unsafe { libc::syscall(libc::SYS_pidfd_open, pid, 0 as libc::c_uint) };
        if fd == -1 {
            return Err(io::Error::last_os_error());
        }
        // SAFETY: the successful syscall returned a newly owned descriptor.
        Ok(unsafe { OwnedFd::from_raw_fd(fd as RawFd) })
    }

    pub(crate) fn poll<const N: usize>(
        fds: [Option<BorrowedFd<'_>>; N],
        timeout_ms: i32,
    ) -> io::Result<[libc::c_short; N]> {
        let mut pollfds = fds.map(|fd| libc::pollfd {
            fd: fd.map_or(-1, |fd| fd.as_raw_fd()),
            events: libc::POLLIN,
            revents: 0,
        });
        // SAFETY: pollfds contains N initialized entries; the descriptors remain borrowed.
        if unsafe { libc::poll(pollfds.as_mut_ptr(), N as libc::nfds_t, timeout_ms) } == -1 {
            return Err(io::Error::last_os_error());
        }
        Ok(pollfds.map(|fd| fd.revents))
    }

    pub(crate) fn redirect_stdio(log: &File) -> io::Result<()> {
        for fd in [libc::STDOUT_FILENO, libc::STDERR_FILENO] {
            // SAFETY: log is open; this is called before starting any supervisor child or thread.
            if unsafe { libc::dup2(log.as_raw_fd(), fd) } == -1 {
                return Err(io::Error::last_os_error());
            }
        }
        Ok(())
    }
}
