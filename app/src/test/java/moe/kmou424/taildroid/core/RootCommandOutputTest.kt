package moe.kmou424.taildroid.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class RootCommandOutputTest {
    @Test
    fun packageManagerUserOutputParsesIdsAndNamesWithoutStatusOrFlags() {
        val output =
            """
            Users:
                UserInfo{0:Owner:13} running
                UserInfo{10:Company: Work} Office:30} running
                UserInfo{999:XSpace:800000}
                UserInfo{42949:TooLarge:10}
                UserInfo{0010:LeadingZero:10}
                UserInfo{2147483648:Overflow:10}
                UserInfo{-1:Invalid:10}
                UserInfo{11:BadFlags:xyz}
            """.trimIndent()
        val expected = listOf(AndroidUser(0, "Owner"), AndroidUser(10, "Company: Work} Office"), AndroidUser(999, "XSpace"))
        assertEquals(expected, parseAndroidUsers(output))
    }

    @Test
    fun packageManagerPackageOutputPreservesExactNamesAndMultiUserUids() {
        val output =
            """
            package:android uid:1000
            package:com.Slack uid:1010402
            package:com.tencent.mm uid:99910248
            package:com.missing.uid
            package:com.bad.uid uid:-1
            package:com.overflow uid:2147483648
            """.trimIndent()
        assertEquals(
            listOf(
                AndroidPackageUid("android", 1000),
                AndroidPackageUid("com.Slack", 1010402),
                AndroidPackageUid("com.tencent.mm", 99910248),
            ),
            parseAndroidPackageUids(output),
        )
        assertEquals(
            listOf(AndroidPackageUid("com.tencent.mm", 99910248)),
            parseAndroidPackageUids(output, userId = 999),
        )
    }

    @Test
    fun packageManagerSkipsFailingSecondaryUserWithoutDiscardingOtherUsers() =
        runBlocking {
            val usersCommand = ShellEscaper.command("/system/bin/pm", "list", "users")
            val user0Command = ShellEscaper.command("/system/bin/pm", "list", "packages", "--user", "0", "-U")
            val user10Command = ShellEscaper.command("/system/bin/pm", "list", "packages", "--user", "10", "-U")
            val user999Command = ShellEscaper.command("/system/bin/pm", "list", "packages", "--user", "999", "-U")
            val runner =
                CommandRunner { command ->
                    when (command) {
                        usersCommand ->
                            CommandResult("Users:\n\tUserInfo{0:Owner:13}\n\tUserInfo{10:Work:30}\n\tUserInfo{999:XSpace:10}", "", 0)
                        user0Command -> CommandResult("package:com.tencent.mm uid:10248", "", 0)
                        user10Command -> CommandResult("", "User 10 is locked", 1)
                        user999Command -> CommandResult("package:com.tencent.mm uid:99910248\npackage:com.stale uid:10248", "", 0)
                        else -> error("Unexpected command: $command")
                    }
                }
            assertEquals(
                mapOf(
                    AndroidUser(0, "Owner") to listOf(AndroidPackageUid("com.tencent.mm", 10248)),
                    AndroidUser(999, "XSpace") to listOf(AndroidPackageUid("com.tencent.mm", 99910248)),
                ),
                runner.listAndroidPackages(),
            )
        }

    @Test
    fun packageManagerEnumeratesPackagesSeparatelyForEachUser() =
        runBlocking {
            val usersCommand = ShellEscaper.command("/system/bin/pm", "list", "users")
            val user0Command = ShellEscaper.command("/system/bin/pm", "list", "packages", "--user", "0", "-U")
            val user999Command = ShellEscaper.command("/system/bin/pm", "list", "packages", "--user", "999", "-U")
            val commands = mutableListOf<String>()
            val runner =
                CommandRunner { command ->
                    commands += command
                    val output =
                        when (command) {
                            usersCommand -> "Users:\n\tUserInfo{0:Owner:13} running\n\tUserInfo{999:XSpace:10}"
                            user0Command -> "package:com.tencent.mm uid:10248"
                            user999Command -> "package:com.tencent.mm uid:99910248"
                            else -> error("Unexpected command: $command")
                        }
                    CommandResult(output, "", 0)
                }
            assertEquals(
                mapOf(
                    AndroidUser(0, "Owner") to listOf(AndroidPackageUid("com.tencent.mm", 10248)),
                    AndroidUser(999, "XSpace") to listOf(AndroidPackageUid("com.tencent.mm", 99910248)),
                ),
                runner.listAndroidPackages(),
            )
            assertEquals(listOf(usersCommand, user0Command, user999Command), commands)
        }

    @Test(timeout = 10_000)
    fun stderrPromptClosesControlWhileStdoutIsStillOpen() {
        val url = "https://login.example/a/example"
        val script = "printf 'To authenticate, visit:\\n\\n\\t%s\\n' '$url' >&2; read -r control; exit 7"
        val process = ProcessBuilder("sh", "-c", script).start()
        try {
            val result = awaitCommandOutput(process) { TailscaleStatusParser.extractAuthUrl(it) != null }
            assertEquals(CommandResult("", "To authenticate, visit:\n\n\t$url", 7), result)
            assertFalse(process.isAlive)
        } finally {
            process.destroyForcibly()
        }
    }

    @Test(timeout = 10_000)
    fun normalExitPreservesBothStreamsAndActualExitCode() {
        val process = ProcessBuilder("sh", "-c", "printf '\\nfirst\\nlast\\n'; printf 'warning\\n' >&2; exit 7").start()
        try {
            assertEquals(CommandResult("\nfirst\nlast", "warning", 7), awaitCommandOutput(process) { false })
        } finally {
            process.destroyForcibly()
        }
    }

    @Test(timeout = 10_000)
    fun earlyStopKillsAChildThatIgnoresControlEof() {
        val process = wedgedChild()
        try {
            val result = awaitCommandOutput(process) { it == "ready\n" }
            assertEquals("ready", result.output)
            assertTrue(result.code != 0)
            assertFalse(process.isAlive)
        } finally {
            process.destroyForcibly()
        }
    }

    @Test(timeout = 10_000)
    fun cancellationKillsAChildThatIgnoresControlEof() {
        val process = wedgedChild()
        val signal = CommandOutputSignal()
        try {
            awaitCommandOutput(process, signal) {
                signal.cancel()
                false
            }
            assertFalse(process.isAlive)
        } finally {
            process.destroyForcibly()
        }
    }

    @Test(timeout = 10_000)
    fun cancellationDuringStartupStopsTheProcessWithoutReadingOutput() =
        runBlocking {
            val process = ProcessBuilder("sh", "-c", "read -r control").start()
            var outputRead = false
            val trackedProcess =
                object : Process() {
                    override fun getInputStream() = process.inputStream.also { outputRead = true }

                    override fun getErrorStream() = process.errorStream.also { outputRead = true }

                    override fun getOutputStream() = process.outputStream

                    override fun waitFor() = process.waitFor()

                    override fun waitFor(
                        timeout: Long,
                        unit: TimeUnit,
                    ) = process.waitFor(timeout, unit)

                    override fun exitValue() = process.exitValue()

                    override fun destroy() = process.destroy()
                }
            val starting = CompletableDeferred<Unit>()
            val release = CountDownLatch(1)
            val runner =
                CancellableRootRunner {
                    starting.complete(Unit)
                    check(release.await(5, TimeUnit.SECONDS))
                    trackedProcess
                }
            val job = launch { runner.execute("unused") }
            try {
                withTimeout(5_000) { starting.await() }
                job.cancel()
                assertFalse(job.isCompleted)
                release.countDown()
                withTimeout(5_000) { job.join() }
                assertFalse(process.isAlive)
                assertFalse(outputRead)
            } finally {
                release.countDown()
                job.cancelAndJoin()
                process.destroyForcibly()
            }
        }

    @Test(timeout = 10_000)
    fun streamsStdoutAndStderrIndependentlyAndPreservesResult() =
        runBlocking {
            val bothReaders = CountDownLatch(2)
            val stdout = mutableListOf<String>()
            val stderr = mutableListOf<String>()
            val runner = wrappedRunner()
            val script = "printf 'first\\nlast\\n'; printf 'warning\\n' >&2; exit 7"
            val result =
                runner.streamLines(ShellEscaper.command("/bin/sh", "-c", script)) { stream, line ->
                    val lines = if (stream == OutputStream.Stdout) stdout else stderr
                    if (lines.isEmpty()) {
                        bothReaders.countDown()
                        check(bothReaders.await(5, TimeUnit.SECONDS))
                    }
                    lines += line
                }
            assertEquals(listOf("first", "last"), stdout)
            assertEquals(listOf("warning"), stderr)
            assertEquals(CommandResult("first\nlast", "warning", 7), result)
        }

    @Test(timeout = 10_000)
    fun midStreamCancellationReapsWrapperChildWatcherAndGrandchildBeforeJoining() =
        runBlocking {
            val wrapper = CompletableDeferred<Process>()
            val started = CompletableDeferred<List<Long>>()
            val script =
                """
                sleep 60 & sleeper=${'$'}!
                trap 'wait "${'$'}sleeper"; exit 143' TERM
                printf '%s %s\n' "${'$'}${'$'}" "${'$'}sleeper"
                wait "${'$'}sleeper"
                """.trimIndent()
            val runner = wrappedRunner { wrapper.complete(it) }
            val job =
                launch {
                    runner.streamLines(ShellEscaper.command("/bin/sh", "-c", script)) { stream, line ->
                        if (stream == OutputStream.Stdout) started.complete(line.split(' ').map(String::toLong))
                    }
                }
            try {
                val process = withTimeout(5_000) { wrapper.await() }
                val (child, sleeper) = withTimeout(5_000) { started.await() }
                assertTrue(isAlive(child))
                assertTrue(isAlive(sleeper))
                val childHandle = ProcessHandle.of(child).orElseThrow()
                val parent = childHandle.parent().orElseThrow()
                val watcher = withTimeout(5_000) { watcherOf(parent, child) }
                job.cancelAndJoin()
                assertFalse(process.isAlive)
                assertFalse(isAlive(child))
                assertFalse(isAlive(sleeper))
                assertFalse(isAlive(watcher))
            } finally {
                job.cancelAndJoin()
            }
        }

    @Test(timeout = 10_000)
    fun fallsBackToKillWhenProcessGroupIgnoresTerm() =
        runBlocking {
            val started = CompletableDeferred<Long>()
            val runner = wrappedRunner()
            val script = "trap '' TERM; printf '%s\\n' \"\$\$\"; exec sleep 60"
            val job =
                launch {
                    runner.streamLines(ShellEscaper.command("/bin/sh", "-c", script)) { stream, line ->
                        if (stream == OutputStream.Stdout) started.complete(line.toLong())
                    }
                }
            try {
                val child = withTimeout(5_000) { started.await() }
                assertTrue(isAlive(child))
                job.cancelAndJoin()
                assertFalse(isAlive(child))
            } finally {
                job.cancelAndJoin()
            }
        }

    private fun wrappedRunner(onStart: (Process) -> Unit = {}): CancellableRootRunner {
        val setsid =
            if (File("/usr/bin/setsid").canExecute()) {
                listOf("/usr/bin/setsid")
            } else {
                listOf("python3", "-c", "import os, sys; os.setsid(); os.execvp(sys.argv[1], sys.argv[1:])")
            }
        return CancellableRootRunner { command -> ProcessBuilder(*rootWrapperArgs("/bin/sh", setsid, command)).start().also(onStart) }
    }

    private fun isAlive(pid: Long): Boolean = ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)

    private suspend fun watcherOf(
        parent: ProcessHandle,
        child: Long,
    ): Long {
        while (true) {
            val children = parent.children().use { it.toList() }
            children.singleOrNull { it.pid() != child }?.let { return it.pid() }
            delay(10)
        }
    }

    private fun wedgedChild(): Process = ProcessBuilder("sh", "-c", "printf 'ready\\n'; while :; do :; done").start()
}
