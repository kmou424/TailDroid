use std::{
    io::{self, BufRead, BufReader, Read, Write},
    os::{fd::AsRawFd, unix::net::UnixStream},
    path::Path,
    time::{Duration, Instant},
};

use crate::json::{self, Value};

const GET_TIMEOUT: Duration = Duration::from_millis(500);
const POST_TIMEOUT: Duration = Duration::from_secs(2);
const MAX_RESPONSE: u64 = 64 * 1024;

#[derive(Debug, PartialEq, Eq)]
pub(crate) struct RuntimeApiStatus {
    pub(crate) extension_version: u32,
    pub(crate) direct_file_root: String,
    pub(crate) direct_file_mode_active: bool,
}

#[derive(Debug, PartialEq, Eq)]
pub(crate) enum TaildropReloadResult {
    Reloaded,
    Unsupported,
    Rejected(String),
}

#[derive(Debug, PartialEq, Eq)]
pub(crate) enum RuntimeProbe {
    Supported(RuntimeApiStatus),
    Unsupported,
    Unavailable,
}

pub(crate) fn get_runtime(socket: &Path) -> RuntimeProbe {
    use RuntimeProbe::*;

    let deadline = Instant::now() + GET_TIMEOUT;
    let Ok(response) = connect(socket, GET_TIMEOUT)
        .and_then(|stream| request(stream, deadline, "GET", "runtime", None))
    else {
        return Unavailable;
    };
    match response.status {
        200 => response
            .body()
            .ok()
            .and_then(|body| parse_runtime(&body))
            .map_or(Unavailable, Supported),
        404 | 405 => Unsupported,
        _ => Unavailable,
    }
}

fn parse_runtime(body: &[u8]) -> Option<RuntimeApiStatus> {
    let mut version = None;
    let mut root = None;
    let mut active = None;
    json::read_object(std::str::from_utf8(body).ok()?, |field, value| {
        match (field, value) {
            ("extensionVersion", Value::Number(text)) if version.is_none() => {
                version = Some(text.parse().ok()?);
            }
            ("directFileRoot", Value::String(text)) if root.is_none() => root = Some(text),
            ("directFileModeActive", Value::Bool(value)) if active.is_none() => {
                active = Some(value)
            }
            ("extensionVersion" | "directFileRoot" | "directFileModeActive", _) => return None,
            _ => {}
        }
        Some(())
    })?;
    Some(RuntimeApiStatus {
        extension_version: version?,
        direct_file_root: root?,
        direct_file_mode_active: active?,
    })
}

pub(crate) fn set_taildrop(socket: &Path, root: &str) -> TaildropReloadResult {
    use TaildropReloadResult::*;

    let mut body = String::from(r#"{"directFileRoot":"#);
    json::string(&mut body, root);
    body.push('}');
    let deadline = Instant::now() + POST_TIMEOUT;
    let stream = match connect(socket, POST_TIMEOUT) {
        Ok(stream) => stream,
        Err(error) => return Rejected(format!("Cannot reach LocalAPI: {error}")),
    };
    match request(stream, deadline, "POST", "taildrop", Some(&body)) {
        Ok(response) => match response.status {
            200 => Reloaded,
            404 | 405 => Unsupported,
            status => Rejected(
                response
                    .body()
                    .ok()
                    .and_then(|body| error_message(&body))
                    .unwrap_or_else(|| format!("LocalAPI returned HTTP {status}")),
            ),
        },
        Err(error) => Rejected(format!("LocalAPI request failed: {error}")),
    }
}

fn error_message(body: &[u8]) -> Option<String> {
    let mut message = None;
    json::read_object(std::str::from_utf8(body).ok()?, |field, value| {
        if let ("error", Value::String(text)) = (field, value) {
            message = Some(text);
        }
        Some(())
    })?;
    message.filter(|message| !message.is_empty())
}

#[cfg(not(target_os = "linux"))]
fn connect(path: &Path, _: Duration) -> io::Result<UnixStream> {
    UnixStream::connect(path)
}

#[cfg(target_os = "linux")]
fn connect(path: &Path, timeout: Duration) -> io::Result<UnixStream> {
    use std::os::{fd::FromRawFd, unix::ffi::OsStrExt};

    let bytes = path.as_os_str().as_bytes();
    // SAFETY: sockaddr_un admits zero initialization; sun_path is NUL-terminated below.
    let mut addr: libc::sockaddr_un = unsafe { std::mem::zeroed() };
    if bytes.is_empty() || bytes.len() >= addr.sun_path.len() || bytes.contains(&0) {
        return Err(io::ErrorKind::InvalidInput.into());
    }
    addr.sun_family = libc::AF_UNIX as libc::sa_family_t;
    for (dest, &byte) in addr.sun_path.iter_mut().zip(bytes) {
        *dest = byte as libc::c_char;
    }
    // SAFETY: these constants request an AF_UNIX stream descriptor.
    let fd = unsafe { libc::socket(libc::AF_UNIX, libc::SOCK_STREAM | libc::SOCK_CLOEXEC, 0) };
    if fd < 0 {
        return Err(io::Error::last_os_error());
    }
    // SAFETY: socket returned a fresh descriptor, now owned by the stream.
    let stream = unsafe { UnixStream::from_raw_fd(fd) };
    // Linux uses SO_SNDTIMEO for AF_UNIX connect when the listener backlog is full.
    stream.set_write_timeout(Some(timeout))?;
    let len = std::mem::offset_of!(libc::sockaddr_un, sun_path) + bytes.len() + 1;
    // SAFETY: addr is initialized and len covers only the pathname and its terminator.
    if unsafe {
        libc::connect(
            stream.as_raw_fd(),
            (&raw const addr).cast(),
            len as libc::socklen_t,
        )
    } != 0
    {
        return Err(io::Error::last_os_error());
    }
    Ok(stream)
}

fn remaining(deadline: Instant) -> io::Result<Duration> {
    let time = deadline.saturating_duration_since(Instant::now());
    if time.is_zero() {
        return Err(io::ErrorKind::TimedOut.into());
    }
    Ok(time)
}

struct TimedStream {
    stream: UnixStream,
    deadline: Instant,
}

impl TimedStream {
    fn io<T>(
        &mut self,
        events: libc::c_short,
        mut operation: impl FnMut(&mut UnixStream) -> io::Result<T>,
    ) -> io::Result<T> {
        loop {
            remaining(self.deadline)?;
            match operation(&mut self.stream) {
                Err(error) if error.kind() == io::ErrorKind::Interrupted => continue,
                Err(error) if error.kind() == io::ErrorKind::WouldBlock => {}
                result => return result,
            }
            let time = remaining(self.deadline)?.as_nanos().div_ceil(1_000_000) as i32;
            let mut fd = libc::pollfd {
                fd: self.stream.as_raw_fd(),
                events,
                revents: 0,
            };
            // SAFETY: fd is initialized and the stream owns the descriptor.
            if unsafe { libc::poll(&raw mut fd, 1, time) } < 0 {
                let error = io::Error::last_os_error();
                if error.kind() != io::ErrorKind::Interrupted {
                    return Err(error);
                }
            }
        }
    }
}

impl Read for TimedStream {
    fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
        self.io(libc::POLLIN, |stream| stream.read(buf))
    }
}

impl Write for TimedStream {
    fn write(&mut self, buf: &[u8]) -> io::Result<usize> {
        self.io(libc::POLLOUT, |stream| stream.write(buf))
    }

    fn flush(&mut self) -> io::Result<()> {
        self.stream.flush()
    }
}

struct Response {
    status: u16,
    reader: BufReader<io::Take<TimedStream>>,
    chunked: bool,
    length: Option<usize>,
}

fn invalid_response() -> io::Error {
    io::Error::new(io::ErrorKind::InvalidData, "Invalid LocalAPI HTTP response")
}

fn line(reader: &mut impl BufRead) -> io::Result<String> {
    let mut line = String::new();
    reader.read_line(&mut line)?;
    if !line.ends_with("\r\n") {
        return Err(invalid_response());
    }
    line.truncate(line.len() - 2);
    Ok(line)
}

fn request(
    stream: UnixStream,
    deadline: Instant,
    method: &str,
    endpoint: &str,
    body: Option<&str>,
) -> io::Result<Response> {
    let mut request = format!(
        "{method} /localapi/v0/taildroid/{endpoint} HTTP/1.1\r\n\
         Host: local-tailscaled.sock\r\nConnection: close\r\n"
    );
    if let Some(body) = body {
        use std::fmt::Write as _;
        let _ = write!(
            request,
            "Content-Type: application/json\r\nContent-Length: {}\r\n\r\n{body}",
            body.len()
        );
    } else {
        request.push_str("\r\n");
    }
    stream.set_nonblocking(true)?;
    let mut stream = TimedStream { stream, deadline };
    stream.write_all(request.as_bytes())?;

    let mut reader = BufReader::new(stream.take(MAX_RESPONSE + 1));
    let (status, chunked, length) = loop {
        let status_line = line(&mut reader)?;
        let mut parts = status_line.split(' ');
        if !matches!(parts.next(), Some("HTTP/1.1" | "HTTP/1.0")) {
            return Err(invalid_response());
        }
        let status = parts.next().ok_or_else(invalid_response)?;
        let status = status
            .parse::<u16>()
            .ok()
            .filter(|&code| status.len() == 3 && (100..=599).contains(&code))
            .ok_or_else(invalid_response)?;
        let mut chunked = false;
        let mut length = None;
        loop {
            let header = line(&mut reader)?;
            if header.is_empty() {
                break;
            }
            let (key, value) = header.split_once(':').ok_or_else(invalid_response)?;
            if key.eq_ignore_ascii_case("Transfer-Encoding") {
                chunked = value.trim().eq_ignore_ascii_case("chunked");
                if !chunked {
                    return Err(invalid_response());
                }
            } else if key.eq_ignore_ascii_case("Content-Length") {
                let size = value.trim().parse().map_err(|_| invalid_response())?;
                if length.replace(size).is_some_and(|old| old != size) {
                    return Err(invalid_response());
                }
            }
        }
        if status >= 200 {
            break (status, chunked, length);
        }
        if status == 101 {
            return Err(invalid_response());
        }
    };
    Ok(Response {
        status,
        reader,
        chunked,
        length,
    })
}

impl Response {
    fn body(mut self) -> io::Result<Vec<u8>> {
        let mut body = Vec::new();
        if self.chunked {
            loop {
                let chunk = line(&mut self.reader)?;
                let size = usize::from_str_radix(chunk.split(';').next().unwrap_or(""), 16)
                    .map_err(|_| invalid_response())?;
                if size == 0 {
                    while !line(&mut self.reader)?.is_empty() {}
                    break;
                }
                self.read_body_bytes(&mut body, size)?;
                let mut crlf = [0; 2];
                self.reader.read_exact(&mut crlf)?;
                if crlf != *b"\r\n" {
                    return Err(invalid_response());
                }
            }
        } else if let Some(length) = self.length {
            self.read_body_bytes(&mut body, length)?;
        } else {
            self.reader.read_to_end(&mut body)?;
        }
        if self.reader.get_ref().limit() == 0 {
            return Err(invalid_response());
        }
        Ok(body)
    }

    fn read_body_bytes(&mut self, body: &mut Vec<u8>, size: usize) -> io::Result<()> {
        let start = body.len();
        let end = start
            .checked_add(size)
            .filter(|&end| end as u64 <= MAX_RESPONSE)
            .ok_or_else(invalid_response)?;
        body.resize(end, 0);
        self.reader.read_exact(&mut body[start..])
    }
}
