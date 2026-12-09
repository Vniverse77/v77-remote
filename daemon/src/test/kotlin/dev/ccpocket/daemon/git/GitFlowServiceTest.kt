package dev.ccpocket.daemon.git

import dev.ccpocket.protocol.GIT_FLOW_COMMIT
import dev.ccpocket.protocol.GIT_FLOW_PR
import dev.ccpocket.protocol.GIT_FLOW_PUSH
import dev.ccpocket.protocol.GIT_FLOW_REMOVE_WORKTREE
import dev.ccpocket.protocol.GIT_FLOW_SUMMARY
import dev.ccpocket.protocol.GitFlowRequest
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Real git in a temp HOME (never the owner's repos), a local bare remote for push, a fake `gh` for the PR step. */
class GitFlowServiceTest {
    @TempDir lateinit var tmp: Path

    private val gitEnv = mapOf(
        "GIT_CONFIG_GLOBAL" to "/dev/null", "GIT_CONFIG_SYSTEM" to "/dev/null", "GIT_CONFIG_NOSYSTEM" to "1",
        "GIT_AUTHOR_NAME" to "T", "GIT_AUTHOR_EMAIL" to "t@example.com",
        "GIT_COMMITTER_NAME" to "T", "GIT_COMMITTER_EMAIL" to "t@example.com",
    )

    private fun home() = File(tmp.toFile(), "home").apply { mkdirs() }.canonicalFile

    private fun sh(dir: File, vararg args: String): String {
        val pb = ProcessBuilder(listOf("git") + args).directory(dir).redirectErrorStream(true)
        pb.environment().putAll(gitEnv)
        val p = pb.start(); p.outputStream.close()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor(30, TimeUnit.SECONDS)
        check(p.exitValue() == 0) { "git ${args.toList()} failed: $out" }
        return out
    }

    private fun repo(name: String = "proj"): File {
        val r = File(home(), name).apply { mkdirs() }
        sh(r, "init", "-q", "-b", "main")
        File(r, "a.txt").writeText("one\n")
        sh(r, "add", "-A"); sh(r, "commit", "-q", "-m", "init")
        return r
    }

    private fun svc(gh: String? = null) = GitFlowService(home = home().path, gitPath = { "/usr/bin/git" }, ghPath = { gh }, env = gitEnv)

    private fun req(dir: File, op: String, message: String? = null, paths: List<String> = emptyList(), force: Boolean = false) =
        GitFlowRequest("r1", dir.path, op, message, paths, force)

    private fun need() = assumeTrue(File("/usr/bin/git").canExecute())

    @Test
    fun worktree_add_makes_branch_and_dir_under_home() {
        need()
        val r = repo()
        val c = svc().createSessionWorktree(r.path, "claude-proj-t001").getOrThrow()
        assertEquals(File(home(), ".v77-worktrees/proj-claude-proj-t001").canonicalPath, c.path)
        assertEquals("v77/claude-proj-t001", c.branch)
        assertTrue(File(c.path, "a.txt").isFile)
        assertEquals("v77/claude-proj-t001", sh(File(c.path), "rev-parse", "--abbrev-ref", "HEAD").trim())
    }

    @Test
    fun worktree_refusals() {
        need()
        val r = repo()
        val s = svc()
        assertTrue(s.createSessionWorktree(r.path, "Bad Name").isFailure)
        assertTrue(s.createSessionWorktree(r.path, "../x").isFailure)
        val plain = File(home(), "plain").apply { mkdirs() }
        assertEquals("not a git repository", s.createSessionWorktree(plain.path, "ok1").exceptionOrNull()?.message)
        val outside = File(tmp.toFile(), "outside").apply { mkdirs() }
        assertEquals("dir not under home", s.createSessionWorktree(outside.path, "ok1").exceptionOrNull()?.message)
        s.createSessionWorktree(r.path, "dup").getOrThrow()
        assertTrue(s.createSessionWorktree(r.path, "dup").isFailure) // branch + folder exist
    }

    @Test
    fun rollback_removes_worktree_and_branch() {
        need()
        val r = repo()
        val s = svc()
        val c = s.createSessionWorktree(r.path, "rb1").getOrThrow()
        s.rollbackWorktree(c)
        assertFalse(File(c.path).exists())
        assertEquals("", sh(r, "branch", "--list", "v77/rb1").trim())
    }

    @Test
    fun summary_commit_all_and_selected() = runBlocking {
        need()
        val r = repo()
        val s = svc()
        File(r, "a.txt").writeText("two\n"); File(r, "b.txt").writeText("new\n"); File(r, "c.txt").writeText("later\n")
        val sum = s.handle(req(r, GIT_FLOW_SUMMARY))
        assertTrue(sum.ok); assertEquals("main", sum.branch); assertEquals(3, sum.files.size)
        assertEquals("?", sum.files.first { it.path == "b.txt" }.code)
        // only a.txt + b.txt
        val c1 = s.handle(req(r, GIT_FLOW_COMMIT, "two files", listOf("a.txt", "b.txt")))
        assertTrue(c1.ok, c1.error)
        assertEquals(listOf("c.txt"), c1.files.map { it.path })
        // the rest, all
        val c2 = s.handle(req(r, GIT_FLOW_COMMIT, "rest"))
        assertTrue(c2.ok, c2.error); assertTrue(c2.files.isEmpty())
        // refusals
        assertFalse(s.handle(req(r, GIT_FLOW_COMMIT, "x")).ok)
        File(r, "d.txt").writeText("d")
        assertEquals("a commit needs a message", s.handle(req(r, GIT_FLOW_COMMIT, "  ")).error)
        assertEquals("invalid file path", s.handle(req(r, GIT_FLOW_COMMIT, "m", listOf("../x"))).error)
        assertEquals("invalid file path", s.handle(req(r, GIT_FLOW_COMMIT, "m", listOf("/etc/passwd"))).error)
    }

    @Test
    fun push_sets_upstream_on_local_bare_remote() = runBlocking {
        need()
        val r = repo()
        val bare = File(tmp.toFile(), "remote.git").apply { mkdirs() }
        sh(bare, "init", "-q", "--bare")
        val s = svc()
        assertEquals("no remote configured", s.handle(req(r, GIT_FLOW_PUSH)).error)
        sh(r, "remote", "add", "origin", bare.path)
        val p = s.handle(req(r, GIT_FLOW_PUSH))
        assertTrue(p.ok, p.error)
        assertEquals("origin/main", p.upstream); assertEquals(0, p.ahead)
        assertTrue(sh(bare, "branch", "--list", "main").contains("main"))
        // a second commit pushes without needing an upstream again
        File(r, "a.txt").writeText("x\n")
        assertTrue(s.handle(req(r, GIT_FLOW_COMMIT, "more")).ahead == 1)
        assertTrue(s.handle(req(r, GIT_FLOW_PUSH)).ok)
    }

    @Test
    fun pr_errors_and_success_with_fake_gh() = runBlocking {
        need()
        val r = repo()
        val bare = File(tmp.toFile(), "remote.git").apply { mkdirs() }
        sh(bare, "init", "-q", "--bare"); sh(r, "remote", "add", "origin", bare.path)
        assertEquals("gh is not installed on the computer", svc(null).handle(req(r, GIT_FLOW_PR)).error)
        val bin = File(tmp.toFile(), "bin").apply { mkdirs() }
        val fakeAuthFail = File(bin, "gh-noauth").apply { writeText("#!/bin/sh\n[ \"\$1\" = auth ] && exit 1\nexit 0\n"); setExecutable(true) }
        assertTrue(svc(fakeAuthFail.path).handle(req(r, GIT_FLOW_PR)).error!!.startsWith("gh is not signed in"))
        val fakeOk = File(bin, "gh-ok").apply { writeText("#!/bin/sh\n[ \"\$1\" = auth ] && exit 0\necho https://example.com/o/r/pull/7\n"); setExecutable(true) }
        assertEquals("push the branch first", svc(fakeOk.path).handle(req(r, GIT_FLOW_PR)).error)
        svc().handle(req(r, GIT_FLOW_PUSH))
        val res = svc(fakeOk.path).handle(req(r, GIT_FLOW_PR))
        assertTrue(res.ok, res.error); assertEquals("https://example.com/o/r/pull/7", res.prUrl)
    }

    @Test
    fun remove_worktree_refuses_dirty_unless_forced_and_never_main() = runBlocking {
        need()
        val r = repo()
        val s = svc()
        val c = s.createSessionWorktree(r.path, "rm1").getOrThrow()
        val wt = File(c.path)
        assertEquals("this is the main checkout, not a linked worktree", s.handle(req(r, GIT_FLOW_REMOVE_WORKTREE, force = true)).error)
        File(wt, "new.txt").writeText("x")
        val refused = s.handle(req(wt, GIT_FLOW_REMOVE_WORKTREE))
        assertFalse(refused.ok); assertTrue(refused.error!!.startsWith("uncommitted changes")); assertTrue(wt.exists())
        assertTrue(refused.worktree)
        val forced = s.handle(req(wt, GIT_FLOW_REMOVE_WORKTREE, force = true))
        assertTrue(forced.ok, forced.error); assertFalse(wt.exists())
        // clean one goes without force
        val c2 = s.createSessionWorktree(r.path, "rm2").getOrThrow()
        assertTrue(s.handle(req(File(c2.path), GIT_FLOW_REMOVE_WORKTREE)).ok)
    }

    @Test
    fun dir_must_be_under_home_and_op_known() = runBlocking {
        need()
        val s = svc()
        val outside = File(tmp.toFile(), "out").apply { mkdirs() }
        assertEquals("dir not under home", s.handle(req(outside, GIT_FLOW_SUMMARY)).error)
        assertEquals("dir not found", s.handle(GitFlowRequest("r", File(home(), "nope").path)).error)
        assertEquals("unsupported git operation", s.handle(GitFlowRequest("r", home().path, "reset --hard")).error)
        val plain = File(home(), "plain").apply { mkdirs() }
        val sum = s.handle(req(plain, GIT_FLOW_SUMMARY))
        assertTrue(sum.ok); assertFalse(sum.isRepo); assertNull(sum.branch)
        assertNotNull(s.handle(req(plain, GIT_FLOW_COMMIT, "x")).error)
    }
}
