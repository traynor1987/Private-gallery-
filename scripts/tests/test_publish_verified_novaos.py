import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import publish_verified_novaos as release

ROOT = Path(__file__).resolve().parents[2]
CANDIDATE = json.loads(subprocess.check_output([
    "git", "show", "1588c76d1573dc2098f1f5402c16026a1ca70e2f:.novaos-stable-candidate.json"
], cwd=ROOT))
CANDIDATE.pop("release_id", None)  # Publication scenario tests select their own draft state.
URL = f"https://github.com/{release.REPO}/releases/tag/{CANDIDATE['tag']}"


class ReleaseChecks(unittest.TestCase):
    def test_build97_requires_exact_pr_evidence_and_production_staging(self):
        policy = release.build97
        candidate = dict(tag="v1.7.51", version_code=97, baseline_code=96,
                         baseline_sha256=policy.BASELINE_DIGEST, regression_run=policy.APP_RUN,
                         regression_branch=policy.FEATURE, source=policy.MERGED_SOURCE, production_run=123,
                         production_head="a" * 40)

        def result(run, head, branch, path, event):
            return dict(id=run, head_sha=head, head_branch=branch, path=path, event=event,
                        head_repository={"full_name": release.REPO}, run_attempt=1,
                        status="completed", conclusion="success")

        def job(name, steps):
            return dict(name=name, conclusion="success",
                        steps=[dict(name=step, conclusion="success") for step in steps])

        regression = result(policy.APP_RUN, policy.CANDIDATE, policy.FEATURE,
                            ".github/workflows/nova-home-intelligence.yml", "pull_request")
        regression["pull_requests"] = []
        production = result(123, candidate["production_head"], "main", policy.WORKFLOW, "push")
        production.update(actor={"id": policy.OWNER}, triggering_actor={"id": policy.OWNER})
        regression_jobs = [job("verify", policy.APP_STEPS)]
        production_job = job("build97-protected", policy.SIGNING_STEPS | {
            "Stage verified Build 97 stable assets", "Retain verified Build 97 production publication inputs",
            "Remove all Build 97 key and APK material",
        })
        release.check_provenance(candidate, regression, regression_jobs, production, [production_job])
        with self.assertRaisesRegex(ValueError, "Wrong Build 97 publication identity"):
            release.check_provenance(dict(candidate, source="1" * 40), regression, regression_jobs,
                                     production, [production_job])
        regression["head_sha"] = "b" * 40
        with self.assertRaisesRegex(ValueError, "source provenance"):
            release.check_provenance(candidate, regression, regression_jobs, production, [production_job])
        regression["head_sha"] = policy.CANDIDATE
        with self.assertRaisesRegex(ValueError, "lacks successful"):
            release.check_provenance(candidate, regression, regression_jobs, production,
                                     [job("build97-protected", policy.SIGNING_STEPS)])

    def test_build97_production_receipts_bind_the_signed_apk_and_updater(self):
        policy = release.build97
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            receipts = root / "receipts"
            upgrade = receipts / "from96"
            upgrade.mkdir(parents=True)
            (root / "private-gallery-release.apk").write_bytes(b"synthetic APK bytes")
            apk_digest = release.digest(root / "private-gallery-release.apk")
            source, production_head = "a" * 40, "b" * 40
            candidate = dict(
                source=source, tag="v1.7.51", version_code=97, baseline_code=96,
                apk_sha256=apk_digest, baseline_sha256=policy.BASELINE_DIGEST,
                regression_run=policy.APP_RUN, production_run=123, production_head=production_head,
            )
            controls = {"test-control": "f" * 64}
            approval = dict(
                source=source, mode="production", candidate=policy.CANDIDATE, approving_id=policy.OWNER,
                version="1.7.51", version_code=97, approval_run=123, approval_commit=production_head,
                regression_run=policy.APP_RUN, regression_sha256=policy.APP_DIGEST, inputs_sha256=controls,
            )
            update = dict(
                result="PASS", source=source, baseline_code=96, candidate_code=97, installed_code=97,
                apk_sha256=apk_digest, discovery="PASS", download_and_verification="PASS",
                android_installer="confirmed",
            )
            proof = dict(update, certificate_sha256=policy.CERTIFICATE, baseline_sha256=policy.BASELINE_DIGEST,
                         seed="PASS", verify="PASS", after_restart="PASS", transport="controlled-loopback")
            (receipts / "owner-approval.json").write_text(json.dumps(approval))
            (receipts / "build97-upgrade.json").write_text(json.dumps(proof))
            (upgrade / "in-app-update.json").write_text(json.dumps(update))
            (upgrade / "upgrade-baseline-sha256.txt").write_text(policy.BASELINE_DIGEST)
            (upgrade / "upgrade-candidate-sha256.txt").write_text(apk_digest)
            with patch.object(policy, "checksums", return_value=controls):
                self.assertEqual(upgrade, release.check_local_receipts(candidate, root, receipts))
                proof["apk_sha256"] = "0" * 64
                (receipts / "build97-upgrade.json").write_text(json.dumps(proof))
                with self.assertRaisesRegex(ValueError, "different signed APK"):
                    release.check_local_receipts(candidate, root, receipts)

    def test_promoted_source_reuses_only_explicit_exact_commit_regression_evidence(self):
        candidate = dict(CANDIDATE)
        candidate.pop("regression_branch", None)
        branch = "feature/novaos-code81-core-apps"
        def record(run_id, source, workflow, evidence_branch):
            return dict(id=run_id, head_sha=source, head_branch=evidence_branch,
                        event="push", head_repository={"full_name": release.REPO},
                        status="completed", conclusion="success", path=".github/workflows/"+workflow,
                        actor={"id": 16270479}, run_attempt=1)
        regression = record(candidate["regression_run"], candidate["source"], "fast-development.yml", branch)
        production = record(candidate["production_run"], candidate["production_head"], "sanctuary-production.yml", "main")
        def jobs(name, mandatory):
            return [dict(name=name, steps=[dict(name=step, conclusion="success") for step in mandatory])]
        arguments = (regression, jobs("home2-integration", release.REGRESSION_STEPS),
                     production, jobs("sanctuary-production", release.PRODUCTION_STEPS))
        with self.assertRaisesRegex(ValueError, "provenance"):
            release.check_provenance(candidate, *arguments)
        candidate["regression_branch"] = branch
        release.check_provenance(candidate, *arguments)
        regression["head_sha"] = "0" * 40
        with self.assertRaisesRegex(ValueError, "provenance"):
            release.check_provenance(candidate, *arguments)
        candidate["regression_branch"] = "unreviewed/branch"
        with self.assertRaisesRegex(ValueError, "Unreviewed"):
            release.check_provenance(candidate, *arguments)

    def test_tag_must_exist_and_resolve_to_approved_source(self):
        with patch.object(release, "api", side_effect=RuntimeError("HTTP 404")):
            with self.assertRaisesRegex(ValueError, "Missing tag"):
                release.verify_tag(CANDIDATE)
        with patch.object(release, "api", return_value={"object": {"type": "commit", "sha": "bad"}}):
            with self.assertRaisesRegex(ValueError, "frozen release source"):
                release.verify_tag(CANDIDATE)
        with patch.object(release, "api", side_effect=[
            {"object": {"type": "tag", "sha": "annotation"}},
            {"object": {"type": "commit", "sha": CANDIDATE["source"]}},
        ]):
            release.verify_tag(CANDIDATE)

    def test_build85_three_part_tag_is_valid_and_bound_to_exact_main_source(self):
        candidate=dict(CANDIDATE,tag="v1.7.39",version_code=85)
        with patch.object(release,"api",return_value={"object":{"type":"commit","sha":candidate["source"]}}):
            self.assertTrue(release.verify_tag(candidate))
        for invalid in ("v1.7","v1.7.39-test","v1.7.39/other"):
            with patch.object(release,"api") as network:
                with self.assertRaisesRegex(ValueError,"Invalid stable release tag"):
                    release.verify_tag(dict(candidate,tag=invalid))
                network.assert_not_called()

    def test_missing_tag_is_pushed_at_exact_source_and_verified(self):
        with patch.object(release, "verify_tag", side_effect=[False, True]), \
                patch.object(release.subprocess, "run") as push:
            release.ensure_tag(CANDIDATE)
        command = push.call_args.args[0]
        self.assertEqual(f"{CANDIDATE['source']}:refs/tags/{CANDIDATE['tag']}", command[-1])
        self.assertNotIn("--force", command)

    def test_existing_tag_is_never_replaced(self):
        with patch.object(release, "verify_tag", side_effect=ValueError("wrong target")), \
                patch.object(release.subprocess, "run") as push:
            with self.assertRaisesRegex(ValueError, "wrong target"):
                release.ensure_tag(CANDIDATE)
        push.assert_not_called()

    def test_tag_permission_failure_stops_before_publication(self):
        with patch.object(release, "verify_tag", return_value=False), \
                patch.object(release.subprocess, "run") as push:
            push.return_value.returncode = 1
            push.return_value.stdout = ""
            push.return_value.stderr = "remote: HTTP 403"
            with self.assertRaisesRegex(ValueError, "HTTP 403.*GitHub App"):
                release.ensure_tag(CANDIDATE)
        push.assert_called_once()

    def test_missing_and_incorrect_assets_are_rejected(self):
        with self.assertRaisesRegex(ValueError, "missing verified assets"):
            release.check_remote_assets({"assets": []}, {"apk": "sha256:expected"})
        with self.assertRaisesRegex(ValueError, "different assets"):
            release.check_remote_assets({"assets": [{"name": "apk", "digest": "wrong"}]}, {"apk": "expected"})

    def test_http_403_is_not_retried(self):
        with tempfile.TemporaryDirectory() as tmp, patch.object(release, "digest", return_value="a"), \
                patch.object(release, "find_release", side_effect=RuntimeError("HTTP 403")) as find, \
                patch.object(release.time, "sleep") as sleep:
            with self.assertRaisesRegex(ValueError, "contents: write"):
                release.publish(CANDIDATE, Path(tmp))
            find.assert_called_once()
            sleep.assert_not_called()

    def test_interrupted_draft_resumes_after_transient_error(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            for name in release.ASSETS:
                (directory / name).write_text(name)
            path = f"https://github.com/{release.REPO}/releases/download/{CANDIDATE['tag']}/"
            assets = [{"name": name, "digest": "sha256:" + release.digest(directory / name),
                       "browser_download_url": path + name} for name in sorted(release.ASSETS)]
            partial = {"draft": True, "prerelease": False, "assets": assets[:1]}
            full = dict(partial, assets=assets)
            latest = dict(full, draft=False, tag_name=CANDIDATE["tag"], html_url=URL)
            with patch.object(release, "find_release", side_effect=[partial, full, full]), \
                    patch.object(release, "gh", side_effect=[RuntimeError("HTTP 503"), b""]) as gh, \
                    patch.object(release, "api", return_value=latest), patch.object(release, "verify_tag"), \
                    patch.object(release.time, "sleep") as sleep:
                self.assertEqual(URL, release.publish(CANDIDATE, directory))
            sleep.assert_called_once_with(1)
            self.assertEqual(("release", "upload"), gh.call_args_list[0].args[:2])
            self.assertEqual(("release", "edit"), gh.call_args_list[1].args[:2])

    def test_pinned_existing_draft_is_reused_by_id_without_listing_or_duplicate_creation(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            for name in release.ASSETS:
                (root/name).write_text(name)
            prefix = f"https://github.com/{release.REPO}/releases/download/{CANDIDATE['tag']}/"
            assets = [dict(name=name, digest="sha256:"+release.digest(root/name), browser_download_url=prefix+name) for name in release.ASSETS]
            draft = dict(id=123, tag_name=CANDIDATE["tag"], draft=True, prerelease=False, assets=[])
            full = dict(draft, assets=assets)
            latest = dict(full, draft=False, html_url=URL)
            with patch.object(release, "api", side_effect=[draft, full, latest]) as api, \
                 patch.object(release, "find_release") as listing, patch.object(release, "gh", return_value=b"") as gh, \
                 patch.object(release, "verify_tag"):
                self.assertEqual(URL, release.publish(dict(CANDIDATE, release_id=123),root))
                listing.assert_not_called()
                self.assertEqual(["releases/123","releases/123","releases/latest"], [c.args[0] for c in api.call_args_list])
                self.assertFalse(any(c.args[:2] == ("release","create") for c in gh.call_args_list))
        with patch.object(release, "api", return_value=dict(id=123, tag_name="wrong")), patch.object(release, "digest", return_value="unchanged"):
            with self.assertRaisesRegex(ValueError,"another candidate"):
                release.publish(dict(CANDIDATE,release_id=123),Path("unused"))

    def test_new_draft_readback_waits_without_creating_a_second_draft(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            for name in release.ASSETS:
                (root / name).write_text(name)
            prefix = f"https://github.com/{release.REPO}/releases/download/{CANDIDATE['tag']}/"
            assets = [dict(name=name, digest="sha256:"+release.digest(root/name),
                           browser_download_url=prefix+name) for name in release.ASSETS]
            draft = dict(draft=True, prerelease=False, assets=[])
            full = dict(draft, assets=assets)
            latest = dict(full, draft=False, tag_name=CANDIDATE["tag"], html_url=URL)
            with patch.object(release, "find_release", side_effect=[None, None, draft, full]), \
                 patch.object(release, "gh", return_value=b"") as gh, \
                 patch.object(release, "api", return_value=latest), \
                 patch.object(release, "verify_tag"), patch.object(release.time, "sleep") as sleep:
                self.assertEqual(URL, release.publish(CANDIDATE, root))
            self.assertEqual(1, sum(call.args[:2] == ("release", "create") for call in gh.call_args_list))
            sleep.assert_called_once_with(1)

    def test_asset_readback_requires_complete_digests_and_rejects_mismatch_immediately(self):
        partial = dict(prerelease=False, draft=True, assets=[])
        complete = dict(partial, assets=[dict(name="apk", digest="sha256:expected")])
        with patch.object(release, "find_release", side_effect=[partial, complete]), patch.object(release.time, "sleep") as sleep:
            self.assertEqual(complete, release.confirmed_release(CANDIDATE["tag"], {"apk": "sha256:expected"}))
            sleep.assert_called_once_with(1)
        wrong = dict(partial, assets=[dict(name="apk", digest="wrong")])
        with patch.object(release, "find_release", return_value=wrong), patch.object(release.time, "sleep") as sleep:
            with self.assertRaisesRegex(ValueError, "different assets"):
                release.confirmed_release(CANDIDATE["tag"], {"apk": "sha256:expected"})
            sleep.assert_not_called()

    def test_asset_confirmation_uses_exact_draft_id_and_rejects_another_tag(self):
        draft = dict(id=123, tag_name=CANDIDATE["tag"], draft=True, prerelease=False, assets=[])
        with patch.object(release, "api", return_value=draft) as api, patch.object(release, "find_release") as listing:
            self.assertEqual(draft, release.confirmed_release(CANDIDATE["tag"], {}, release_id=123))
            api.assert_called_once_with("releases/123")
            listing.assert_not_called()
        with patch.object(release, "api", return_value=dict(draft, tag_name="v0.0.0.0")):
            with self.assertRaisesRegex(ValueError, "another candidate"):
                release.confirmed_release(CANDIDATE["tag"], {}, release_id=123)

    def test_latest_readback_waits_for_visibility_and_fails_closed_when_missing(self):
        latest = dict(tag_name=CANDIDATE["tag"], draft=False, prerelease=False, assets=[])
        with patch.object(release, "api", side_effect=[RuntimeError("HTTP 404"), latest]), patch.object(release.time, "sleep") as sleep:
            self.assertEqual(latest, release.confirmed_release(CANDIDATE["tag"], {}, stable=True))
            sleep.assert_called_once_with(1)
        with patch.object(release, "find_release", return_value=None) as find, patch.object(release.time, "sleep"):
            with self.assertRaisesRegex(ValueError, "bounded readback"):
                release.confirmed_release(CANDIDATE["tag"])
            self.assertEqual(4, find.call_count)

    def test_stable_readback_distinguishes_pinned_predecessor_from_conflicting_release(self):
        latest = dict(id=123, tag_name=CANDIDATE['tag'], draft=False, prerelease=False, assets=[])
        previous = dict(latest, id=122, tag_name='v1.0.0')
        with patch.object(release, 'api', side_effect=[previous, latest]), patch.object(release.time, 'sleep') as sleep:
            self.assertEqual(latest, release.confirmed_release(CANDIDATE['tag'], {}, stable=True, release_id=123,
                                                               previous_release_id=122))
            sleep.assert_called_once_with(1)
        for conflict in (dict(latest, id=124), dict(previous, id=124)):
            with self.subTest(conflict=conflict), patch.object(release, 'api', return_value=conflict), \
                    patch.object(release.time, 'sleep') as sleep:
                with self.assertRaisesRegex(ValueError, 'another candidate|expected predecessor'):
                    release.confirmed_release(CANDIDATE['tag'], {}, stable=True, release_id=123,
                                              previous_release_id=122)
                sleep.assert_not_called()

    def test_build102_must_use_strict_publication(self):
        with patch.object(release, 'gh') as gh, patch.object(release, 'find_release') as listing:
            with self.assertRaisesRegex(ValueError, 'exact stable predecessor'):
                release.publish(dict(CANDIDATE, tag='v2.2.0', version_code=102), Path('unused'))
        gh.assert_not_called()
        listing.assert_not_called()

    def test_draft_recovery_with_wrong_stable_predecessor_is_read_only(self):
        draft = dict(id=123, tag_name=CANDIDATE['tag'], draft=True, prerelease=False, assets=[])
        conflict = dict(draft, id=124, tag_name='v1.0.0', draft=False)
        with patch.object(release, 'api', side_effect=[draft, conflict]) as api, \
                patch.object(release, 'gh') as gh, patch.object(release, 'digest', return_value='unchanged'), \
                patch.object(release, 'verify_tag'):
            with self.assertRaisesRegex(ValueError, 'expected predecessor'):
                release.publish(dict(CANDIDATE, release_id=123, previous_release_id=122), Path('unused'))
            self.assertEqual([entry.args[0] for entry in api.call_args_list], ['releases/123', 'releases/latest'])
            gh.assert_not_called()

    def strict_release_fixture(self, root):
        for name in release.ASSETS:
            (root / name).write_text(name)
        tag = CANDIDATE['tag']
        prefix = f'https://github.com/{release.REPO}/releases/download/{tag}/'
        assets = [dict(name=name, id=index, state='uploaded', digest='sha256:' + release.digest(root / name),
                       browser_download_url=prefix + name) for index, name in enumerate(sorted(release.ASSETS), 601)]
        draft = dict(id=123, tag_name=tag, draft=True, prerelease=False, assets=[])
        previous = dict(id=122, tag_name='v1.0.0', draft=False, prerelease=False)
        full = dict(draft, assets=assets)
        stable = dict(full, draft=False, html_url=URL)
        return draft, previous, full, stable

    def test_strict_first_publication_never_adopts_a_preexisting_draft(self):
        draft = dict(id=123, tag_name=CANDIDATE['tag'], draft=True, prerelease=False, assets=[])
        with patch.object(release, 'find_release', return_value=draft) as listing, \
                patch.object(release, 'verify_tag'), patch.object(release, 'digest', return_value='unchanged'), \
                patch.object(release, 'gh') as gh:
            with self.assertRaisesRegex(ValueError, 'Existing release requires separately authorized pinned recovery'):
                release.publish(dict(CANDIDATE, previous_release_id=122), Path('unused'))
        listing.assert_called_once_with(CANDIDATE['tag'])
        gh.assert_not_called()

    def test_strict_create_error_never_discovers_or_adopts_a_draft(self):
        previous = dict(id=122, tag_name='v1.0.0', draft=False, prerelease=False)
        with patch.object(release, 'find_release', side_effect=[None, dict(id=123)]) as listing, \
                patch.object(release, 'api', return_value=previous) as api, patch.object(release, 'verify_tag'), \
                patch.object(release, 'digest', return_value='unchanged'), \
                patch.object(release, 'gh', side_effect=RuntimeError('HTTP 503')) as gh, \
                patch.object(release.time, 'sleep') as sleep:
            with self.assertRaisesRegex(ValueError, 'draft creation.*separately authorized pinned recovery'):
                release.publish(dict(CANDIDATE, previous_release_id=122), Path('unused'))
        listing.assert_called_once_with(CANDIDATE['tag'])
        api.assert_called_once_with('releases/latest')
        self.assertEqual(gh.call_args.args[:4], ('api', '--method', 'POST', f'repos/{release.REPO}/releases'))
        sleep.assert_not_called()

    def test_created_draft_substitution_prevents_numeric_upload(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            draft, previous, _, _ = self.strict_release_fixture(root)
            substitution = dict(draft, id=124)
            with patch.object(release, 'find_release', return_value=None) as listing, \
                    patch.object(release, 'api', side_effect=[previous, substitution]) as api, \
                    patch.object(release, 'verify_tag'), patch.object(release, 'gh', return_value=json.dumps(draft)) as gh:
                with self.assertRaisesRegex(ValueError, 'Release ID refers to another candidate'):
                    release.publish(dict(CANDIDATE, previous_release_id=122), root)
        listing.assert_called_once()
        gh.assert_called_once()
        self.assertEqual([entry.args[0] for entry in api.call_args_list], ['releases/latest', 'releases/123'])

    def test_strict_publication_pins_create_id_and_mutates_only_by_numeric_id(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            draft, previous, full, stable = self.strict_release_fixture(root)
            responses = [previous, RuntimeError('HTTP 404'), draft, previous, previous, full, previous, stable]
            writes = [draft, *full['assets'], stable]
            with patch.object(release, 'api', side_effect=responses) as api, \
                    patch.object(release, 'find_release', return_value=None) as listing, \
                    patch.object(release, 'gh', side_effect=[json.dumps(row) for row in writes]) as gh, \
                    patch.object(release, 'verify_tag'), patch.object(release.time, 'sleep') as sleep:
                self.assertEqual(URL, release.publish(dict(CANDIDATE, previous_release_id=122), root))
            listing.assert_called_once_with(CANDIDATE['tag'])
            self.assertEqual([entry.args[0] for entry in api.call_args_list],
                             ['releases/latest', 'releases/123', 'releases/123', 'releases/latest', 'releases/latest',
                              'releases/123', 'releases/latest', 'releases/latest'])
            readbacks = release.REPO + '/releases/123'
            self.assertEqual([entry.args[3] for entry in gh.call_args_list[1:-1]],
                             [f'https://uploads.github.com/repos/{readbacks}/assets?name={asset["name"]}'
                              for asset in full['assets']])
            self.assertEqual(gh.call_args.args[:4], ('api', '--method', 'PATCH', f'repos/{readbacks}'))
            self.assertEqual([entry.args[0] for entry in sleep.call_args_list], [1, 1])

    def test_ambiguous_upload_stops_and_separate_pinned_recovery_uploads_only_missing_assets(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            draft, previous, full, stable = self.strict_release_fixture(root)
            candidate = dict(CANDIDATE, release_id=123, previous_release_id=122)
            attempted = dict(draft, assets=full['assets'][:1])
            with patch.object(release, 'api', side_effect=[attempted, previous]), \
                    patch.object(release, 'gh', side_effect=RuntimeError('HTTP 503')) as gh, \
                    patch.object(release, 'find_release') as listing, patch.object(release, 'verify_tag'), \
                    patch.object(release.time, 'sleep') as sleep:
                with self.assertRaisesRegex(ValueError, 'asset upload.*separately authorized pinned recovery'):
                    release.publish(candidate, root)
                gh.assert_called_once()
                listing.assert_not_called()
                sleep.assert_not_called()
            resumed = dict(draft, assets=full['assets'][:2])
            with patch.object(release, 'api', side_effect=[resumed, previous, previous, full, stable]), \
                    patch.object(release, 'gh', side_effect=[json.dumps(full['assets'][-1]), json.dumps(stable)]) as gh, \
                    patch.object(release, 'find_release') as listing, patch.object(release, 'verify_tag'):
                self.assertEqual(URL, release.publish(candidate, root))
                self.assertEqual(gh.call_args_list[0].args[-1], str(root / full['assets'][-1]['name']))
                self.assertEqual(gh.call_args_list[1].args[3], f'repos/{release.REPO}/releases/123')
                listing.assert_not_called()

    def test_uploaded_asset_id_substitution_blocks_promotion_even_for_identical_bytes(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            draft, previous, full, _ = self.strict_release_fixture(root)
            candidate = dict(CANDIDATE, release_id=123, previous_release_id=122)
            responses = [dict(draft, assets=full['assets'][:2]), previous, previous, full]
            replacement = dict(full['assets'][-1], id=700)
            with patch.object(release, 'api', side_effect=responses), patch.object(release, 'verify_tag'), \
                    patch.object(release, 'gh', return_value=json.dumps(replacement)) as gh:
                with self.assertRaisesRegex(ValueError, 'verified assets changed before promotion'):
                    release.publish(candidate, root)
        gh.assert_called_once()

    def test_strict_promotion_rechecks_the_exact_sealed_draft_after_admission_callback(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            _, previous, full, _ = self.strict_release_fixture(root)
            candidate = dict(CANDIDATE, release_id=123, previous_release_id=122)
            remote = {"draft": full}

            def mutate_after_admission():
                changed = dict(full['assets'][-1], id=700)
                remote['draft'] = dict(full, assets=[*full['assets'][:-1], changed])

            def read(endpoint):
                return remote['draft'] if endpoint == 'releases/123' else previous

            with patch.object(release, 'api', side_effect=read), patch.object(release, 'verify_tag'), \
                    patch.object(release, 'gh') as gh:
                with self.assertRaisesRegex(ValueError, 'verified assets changed before promotion'):
                    release.publish(candidate, root, before_promote=mutate_after_admission)
        gh.assert_not_called()

    def test_ambiguous_promotion_needs_separate_pinned_recovery_and_never_repeats_the_patch(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            _, previous, full, stable = self.strict_release_fixture(root)
            candidate = dict(CANDIDATE, release_id=123, previous_release_id=122)
            with patch.object(release, 'api', side_effect=[full, previous, previous, full]), \
                    patch.object(release, 'verify_tag'), patch.object(release, 'find_release') as listing, \
                    patch.object(release, 'gh', side_effect=RuntimeError('HTTP 503')) as gh, \
                    patch.object(release.time, 'sleep') as sleep:
                with self.assertRaisesRegex(ValueError, 'draft promotion.*separately authorized pinned recovery'):
                    release.publish(candidate, root)
                gh.assert_called_once()
                self.assertEqual(gh.call_args.args[:4], ('api', '--method', 'PATCH', f'repos/{release.REPO}/releases/123'))
                listing.assert_not_called()
                sleep.assert_not_called()
            with patch.object(release, 'api', side_effect=[stable, stable]), patch.object(release, 'verify_tag'), \
                    patch.object(release, 'find_release') as listing, patch.object(release, 'gh') as gh:
                self.assertEqual(URL, release.publish(candidate, root))
                gh.assert_not_called()
                listing.assert_not_called()

    def test_upgrade_receipts_are_bound_to_source_and_apk(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            upgrade = root / "from80"
            upgrade.mkdir()
            approval = {
                "source": CANDIDATE["source"], "version": CANDIDATE["tag"][1:],
                "version_code": CANDIDATE["version_code"], "approval_run": CANDIDATE["production_run"],
                "regression_run": CANDIDATE["regression_run"], "approval_commit": CANDIDATE["production_head"],
            }
            (root / "owner-approval.json").write_text(json.dumps(approval))
            (upgrade / "upgrade-baseline-sha256.txt").write_text(CANDIDATE["baseline_sha256"])
            (upgrade / "upgrade-candidate-sha256.txt").write_text(CANDIDATE["apk_sha256"])
            rehearsal=dict(result="PASS",source=CANDIDATE["source"],baseline_code=CANDIDATE["baseline_code"],candidate_code=CANDIDATE["version_code"],installed_code=CANDIDATE["version_code"],apk_sha256=CANDIDATE["apk_sha256"],discovery="PASS",download_and_verification="PASS",android_installer="confirmed")
            (upgrade/"in-app-update.json").write_text(json.dumps(rehearsal))
            with patch.object(release, "digest", return_value=CANDIDATE["apk_sha256"]):
                self.assertEqual(upgrade, release.check_local_receipts(CANDIDATE, root, root))
                with self.assertRaisesRegex(ValueError, "another release"):
                    release.check_local_receipts(dict(CANDIDATE, source="0" * 40), root, root)
            for field in ("baseline_code", "candidate_code", "installed_code"):
                (upgrade/"in-app-update.json").write_text(json.dumps(dict(rehearsal, **{field: rehearsal[field]-1})))
                with patch.object(release,"digest",return_value=CANDIDATE["apk_sha256"]):
                    with self.assertRaisesRegex(ValueError,"in-app Android upgrade"):
                        release.check_local_receipts(CANDIDATE,root,root)
            (upgrade/"in-app-update.json").write_text(json.dumps(dict(rehearsal,apk_sha256="0"*64)))
            with patch.object(release,"digest",return_value=CANDIDATE["apk_sha256"]):
                with self.assertRaisesRegex(ValueError,"in-app Android upgrade"):
                    release.check_local_receipts(CANDIDATE,root,root)
            with patch.object(release, "digest", return_value="0" * 64):
                with self.assertRaisesRegex(ValueError, "immutable candidate"):
                    release.check_local_receipts(CANDIDATE, root, root)


if __name__ == "__main__":
    unittest.main()
