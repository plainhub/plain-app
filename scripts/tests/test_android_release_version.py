import os
from pathlib import Path
import subprocess
import tempfile
import textwrap
import unittest

WORKFLOW = Path(__file__).resolve().parents[2] / ".github/workflows/release.yml"


class AndroidReleaseVersionTest(unittest.TestCase):
    def setUp(self):
        root = Path(self.enterContext(tempfile.TemporaryDirectory()))
        self.repo = root / "checkout"
        self.repo.mkdir()
        subprocess.run(["git", "init", "--bare", str(root / "remote")], check=True, capture_output=True)
        self.git("init", "-b", "main")
        self.git("config", "core.hooksPath", "/dev/null")
        self.git("config", "commit.gpgsign", "false")
        self.git("config", "user.name", "Fixture")
        self.git("config", "user.email", "fixture@localhost")
        self.git("remote", "add", "origin", str(root / "remote"))
        self.gradle = self.repo / "app/build.gradle.kts"
        self.gradle.parent.mkdir()
        self.write_version("4.0.4", 718)
        self.commit()
        self.git("tag", "v4.0.4")
        self.git("push", "origin", "main", "--tags")
        self.output = root / "output"
        self.dispatch = root / "dispatch"
        (root / "gh").write_text('#!/bin/sh\nprintf "%s\\n" "$@" >> "$DISPATCH_LOG"\n')
        (root / "gh").chmod(0o755)

    def git(self, *args):
        return subprocess.run(["git", *args], cwd=self.repo, check=True, capture_output=True, text=True).stdout.strip()

    def write_version(self, version, code):
        self.gradle.write_text(f'        val vCode = {code}\n        versionCode = vCode - singleAbiNum\n        versionName = "{version}"\n')

    def commit(self):
        self.git("add", "app/build.gradle.kts")
        self.git("commit", "-m", "Fixture")

    def run_step(self, version, expected=""):
        step = WORKFLOW.read_text().split("      - name: Prepare Android release version\n", 1)[1]
        script = textwrap.dedent(step.split("        run: |\n", 1)[1].split("\n  persist-published-version:", 1)[0])
        env = dict(os.environ, GITHUB_REF="refs/heads/main", GITHUB_SHA=self.git("rev-parse", "HEAD"), GITHUB_OUTPUT=str(self.output),
                   RELEASE_VERSION=version, PREPARED_SHA=expected, DRAFT_ONLY="true",
                   DISPATCH_LOG=str(self.dispatch), PATH=f"{self.dispatch.parent}:{os.environ['PATH']}")
        return subprocess.run(["bash", "-e", "-o", "pipefail", "-c", script], cwd=self.repo,
                              env=env, capture_output=True, text=True)

    def run_published_step(self, tag, sha):
        step = WORKFLOW.read_text().split("      - name: Write published Android version to main\n", 1)[1]
        script = textwrap.dedent(step.split("        run: |\n", 1)[1].split("\n  apk:", 1)[0])
        env = dict(os.environ, RELEASE_TAG=tag, GITHUB_SHA=sha)
        return subprocess.run(["bash", "-e", "-o", "pipefail", "-c", script], cwd=self.repo,
                              env=env, capture_output=True, text=True)

    def test_new_version_is_committed_and_rerun_does_not_increment_again(self):
        first = self.run_step("4.0.5")
        self.assertEqual(first.returncode, 0, first.stderr)
        sha = self.git("rev-parse", "HEAD")
        self.assertEqual(self.git("rev-parse", "origin/main"), sha)
        self.assertIn("val vCode = 721", self.gradle.read_text())
        self.assertIn('versionName = "4.0.5"', self.gradle.read_text())
        self.assertNotIn("build=true", self.output.read_text() if self.output.exists() else "")
        args = self.dispatch.read_text()
        self.assertIn(f"prepared_sha={sha}", args)
        self.assertIn("draft_only=true", args)
        again = self.run_step("4.0.5", sha)
        self.assertEqual(again.returncode, 0, again.stderr)
        self.assertEqual(self.git("rev-parse", "HEAD"), sha)
        self.assertEqual(self.output.read_text(), "build=true\n")
        self.assertEqual(self.dispatch.read_text(), args)

    def test_next_release_increments_from_previous_tag(self):
        self.write_version("4.0.5", 721)
        self.commit()
        self.git("tag", "v4.0.5")
        self.git("push", "origin", "main", "--tags")
        self.assertEqual(self.run_step("4.0.6").returncode, 0)
        self.assertIn("val vCode = 724", self.gradle.read_text())

    def test_next_release_increments_before_the_previous_tag_exists(self):
        self.assertEqual(self.run_step("4.0.5").returncode, 0)
        self.assertEqual(self.git("tag"), "v4.0.4")
        first = self.git("rev-parse", "HEAD")
        self.assertEqual(self.run_step("4.0.5", first).returncode, 0)
        result = self.run_step("4.0.6")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("val vCode = 724", self.gradle.read_text())
        second = self.git("rev-parse", "HEAD")
        self.assertEqual(self.run_step("4.0.6", second).returncode, 0)
        self.assertEqual(self.git("rev-parse", "HEAD"), second)

    def test_existing_increment_is_reused_for_the_next_release(self):
        self.write_version("4.0.4", 721)
        self.commit()
        self.git("push", "origin", "main")
        result = self.run_step("4.0.5")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("val vCode = 721", self.gradle.read_text())

    def test_existing_release_and_wrong_commit_do_not_mutate_files(self):
        self.assertNotEqual(self.run_step("4.0.4").returncode, 0)
        self.assertNotEqual(self.run_step("4.0.5", "0" * 40).returncode, 0)
        self.assertFalse(self.dispatch.exists())
        self.assertEqual(self.git("status", "--porcelain"), "")

    def test_published_version_is_written_back_once_and_does_not_downgrade_main(self):
        self.write_version("4.0.5", 721)
        self.commit()
        published = self.git("rev-parse", "HEAD")
        self.git("tag", "v4.0.5")
        self.write_version("4.0.4", 718)
        self.commit()
        self.git("push", "origin", "main", "--tags")

        result = self.run_published_step("v4.0.5", published)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("val vCode = 721", self.gradle.read_text())
        self.assertIn('versionName = "4.0.5"', self.gradle.read_text())
        synced = self.git("rev-parse", "HEAD")
        self.assertEqual(self.git("rev-parse", "origin/main"), synced)
        self.assertEqual(self.run_published_step("v4.0.5", published).returncode, 0)
        self.assertEqual(self.git("rev-parse", "HEAD"), synced)

        self.write_version("4.0.6", 724)
        self.commit()
        newer = self.git("rev-parse", "HEAD")
        self.assertEqual(self.run_published_step("v4.0.5", published).returncode, 0)
        self.assertEqual(self.git("rev-parse", "HEAD"), newer)

    def run_draft(self):
        step = WORKFLOW.read_text().split("      - name: Create GitHub Release draft\n", 1)[1]
        script = textwrap.dedent(step.split("        run: |\n", 1)[1].split("\n  #", 1)[0])
        self.git("config", f"url.{self.repo.parent / 'remote'}.insteadOf", "https://github.com/fixture/app.git")
        (self.repo.parent / "gh").write_text("""#!/bin/bash
set -eu
case "$1 $2" in
    'release view') exit 1 ;;
    'api repos/fixture/app/git/refs')
        [[ "$*" == *"ref=refs/tags/v4.0.5"* && "$*" == *"sha=$GITHUB_SHA"* ]]
        git push origin "$GITHUB_SHA:refs/tags/v4.0.5" ;;
    'release create')
        [[ "$3" == v4.0.5 && "$*" == *--verify-tag* && "$*" == *--draft* ]]
        test "$(git ls-remote origin refs/tags/v4.0.5 | cut -f1)" = "$GITHUB_SHA"
        touch "$DISPATCH_LOG" ;;
    *) exit 2 ;;
esac
""")
        env = dict(os.environ, GITHUB_REPOSITORY="fixture/app", GITHUB_SHA=self.git("rev-parse", "HEAD"),
                   VERSION="4.0.5", DISPATCH_LOG=str(self.dispatch), PATH=f"{self.dispatch.parent}:{os.environ['PATH']}")
        return subprocess.run(["bash", "-eo", "pipefail", "-c", script], cwd=self.repo, env=env, capture_output=True, text=True)

    def test_draft_requires_the_build_tag_and_can_reuse_it(self):
        for _ in range(2):
            result = self.run_draft()
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertTrue(self.dispatch.exists())
            self.dispatch.unlink()

    def test_draft_rejects_tag_on_other_commit(self):
        self.git("push", "origin", "HEAD:refs/tags/v4.0.5")
        self.write_version("4.0.5", 721)
        self.commit()
        self.assertNotEqual(self.run_draft().returncode, 0)
        self.assertFalse(self.dispatch.exists())

    def test_temporary_published_tag_fails_the_workflow(self):
        result = self.run_published_step("untagged-7822c6e003a6d9e00ebd", self.git("rev-parse", "HEAD"))
        self.assertNotEqual(result.returncode, 0)
        self.assertNotIn("startsWith(github.event.release.tag_name", WORKFLOW.read_text())
