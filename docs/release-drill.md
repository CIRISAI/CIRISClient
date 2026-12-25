# Client release drill sheet

The steps of a client release in order, with the clock times of the last releases beside them. Times are UTC
(the desk is UTC−6). They are read from the tag, the publish run's jobs, the prebuilt release's asset, PyPI and
the GitHub release. No judgements: the numbers are what happened.

`packaging/release_tools.py` does steps 2, 6, 7 and 9 and the checks between them. How 0.7.1 went, step by step, is in
`docs/handoff/2026-12-23.md`, section 7.

## The drill

| # | Step | Where | Done when |
|---|---|---|---|---|---|
| 1 | Everything for the release is on main, or on the release branch | pull requests | the last change is in |
| 2 | Release branch: `VERSION`, the wasm pin, the compat row | a fresh worktree of `origin/main` | `compat/validate.py` and `check_vendoring.py` pass |
| 3 | The release branch's own build is the gate | its merge-back pull request | every job is green on the head |
| 4 | The card export runs on the release tree | `check_csd5.py --export` | it writes its file with 0 failing cards |
| 5 | Optional: the iOS framework is built and uploaded before the tag, so that the publish run only has to restore it | `packaging/build_xcframework_local.sh`, under the build lock | `shared-<key>.xcframework.zip` is on the `xcframework-prebuilt` release |
| 6 | The tag is pushed | `git tag -a vX.Y.Z`, `git push origin vX.Y.Z` | `publish.yml` starts |
| 7 | The publish run: the iOS framework (restored from step 5, or linked in two jobs and put together), seven wheels, the AAR | `publish.yml` | every build job is green |
| 8 | The release assets are attached | `release-assets` job | the release lists five assets |
| 9 | The wheels are uploaded | `publish to pypi` job | PyPI lists the files |
| 10 | The consumers are told | the agent and server sessions | the tag, what it carries, what was tested |
| 11 | The release branch is merged back | its pull request | merged |

## Clock times

| Step | 0.6.9 | 0.6.10 | 0.6.11 | 0.6.12 | 0.6.13 |
|---|---|---|---|---|---|
| Last change in | 08:37:45 (#440) | 19:43:28 (#452) | 00:50:44 (a36a86d4) | 14:25:10 (#483) | 05:54:09 (9163b432) |
| First release commit made | 07:40:58 | 19:43:57 | 23:08:37 (42b68fbe) | 14:29:27 (76011649) | 05:54:09 (af160f4a) |
| Release commit that was tagged | 07:40:58 | 19:43:57 | 00:50:44 (a36a86d4) | 14:29:27 (76011649) | 05:54:09 (af160f4a) |
| iOS framework uploaded | 08:17:43 | 20:22:32 | 01:37:24 | 15:15:32 | 06:27:43 |
| Tag pushed | 08:37:54 | 20:22:53 | 01:37:45 | 15:15:52 | 06:38:57 |
| First job started | 08:43:49 | 20:26:11 | 01:41:27 | 15:16:00 | 06:40:16 |
| Last build job finished | 09:22:40 | 21:23:50 | 02:23:32 | 18:01:13, on a rerun (seven of eight by 15:42:56) | 07:19:39 |
| Release assets job finished | 09:18:15, success | 21:19:50, failure | 02:13:03, success | 15:40:37, success | 07:20:53, success |
| Release assets on the release | 09:18:07 | 21:36:27, attached by hand | 02:12:53 | 15:40:28 | 07:20:51 |
| PyPI upload job started | 09:24:13 | 21:46:06 | 02:28:41 | 18:01:33 | 07:20:29 |
| Wheels on PyPI | 09:25:07 | 21:46:46 | 02:29:33 | 18:02:38 | 07:21:24 |
| Merge-back opened | 09:28:32 (#442) | 21:48:59 (#463) | 23:08:55 (#467) | 14:29:31 (#485) | 05:54:21 (#497) |
| Merge-back merged | 15:43:42 | 22:46:09 | 02:31:03 | 18:03:17 | 06:39:20 |

For 0.6.11 the merge-back pull request was opened before the tag and was the release branch's gate. Three changes
came onto the branch after its first release commit: the trust chip fix (#466, merged in at 23:20), the owner's
on-device ruling (43d94713 and the translate lane's eef451ef), and the background gate (d97ad3c3, and a36a86d4).
Each moved the iOS framework key, so the framework was built three times; the first two builds were stopped before
they finished.

For 0.6.12 the `wheel (macos-arm64)` job was created at 15:15:57, was given no runner, and was cancelled at 15:40:06,
so the PyPI job was skipped. The failed jobs were rerun at 17:51:35; the wheel then waited 4 s and ran 9 min 34 s.
The release commit and its gate run (49309491841) were made at 14:29; nothing was added to the branch after it.

For 0.6.13 the fix (#494) and the release commit were made together, on one branch whose pull request (#497) was the
gate. Agent 3.0.10 was held for it. Every job got a runner on the first attempt.

## Durations

| Interval | 0.6.9 | 0.6.10 | 0.6.11 | 0.6.12 | 0.6.13 |
|---|---|---|---|---|---|
| First release commit → tag | 56 min 56 s | 38 min 56 s | 2 h 29 min 8 s | 46 min 25 s | 44 min 48 s |
| Tagged release commit → framework uploaded | 36 min 45 s | 38 min 35 s | 46 min 40 s | 46 min 5 s | 33 min 34 s |
| Framework uploaded → tag | 20 min 11 s | 21 s | 21 s | 20 s | 11 min 14 s |
| Tag → first job started | 5 min 55 s | 3 min 18 s | 3 min 42 s | 8 s | 1 min 19 s |
| Tag → last build job finished | 44 min 46 s | 60 min 57 s | 45 min 47 s | 2 h 45 min 21 s | 40 min 42 s |
| Tag → release assets on the release | 40 min 13 s | 73 min 34 s | 35 min 8 s | 24 min 36 s | 41 min 54 s |
| Tag → wheels on PyPI | 47 min 13 s | 83 min 53 s | 51 min 48 s | 2 h 46 min 46 s | 42 min 27 s |
| First release commit → wheels on PyPI | 1 h 44 min 9 s | 2 h 2 min 49 s | 3 h 20 min 56 s | 3 h 33 min 11 s | 1 h 27 min 15 s |
| Merge-back opened → merged | 6 h 15 min 10 s | 57 min 10 s | 3 h 22 min 8 s | 3 h 33 min 46 s | 44 min 59 s |

## The publish run, job by job

Wait is from the job being created to a runner starting it. Run is from start to finish.

| Job | Runner | 0.6.9 wait | 0.6.9 run | 0.6.10 wait | 0.6.10 run | 0.6.11 wait | 0.6.11 run | 0.6.12 wait | 0.6.12 run | 0.6.13 wait | 0.6.13 run |
|---|---|---|---|---|---|---|---|---|---|---|---|
| ios-xcframework (restores the upload) | macOS | 5:51 | 2:43 | 3:13 | 2:56 | 4:25 | 2:40 | 7:41 | 2:20 | 1:18 | 2:20 |
| wheel (windows-x86_64) | Windows | 17:55 | 8:53 | 3:38 | 8:12 | 12:16 | 8:59 | 1:04 | 7:48 | 11:21 | 8:26 |
| wheel (macos-arm64) | macOS | 18:49 | 7:50 | 37:39 | 9:05 | 11:22 | 9:47 | 24:09, no runner; 0:04 on the rerun | 9:34 | 5:35 | 8:31 |
| wheel (macos-x86_64) | macOS | 25:43 | 9:23 | 4:58 | 10:31 | 3:35 | 13:44 | 7:43 | 13:20 | 15:28 | 15:02 |
| wheel (linux-x86_64) | Linux | 22:42 | 22:00 | 41:04 | 19:48 | 9:38 | 36:02 | 0:03 | 26:56 | 3:46 | 36:55 |
| wheel (wasm) | Linux | 10:18 | 22:17 | 19:56 | 21:49 | 10:35 | 23:42 | 0:03 | 22:44 | 17:21 | 20:46 |
| wheel (universal) | Linux | 25:47 | 0:20 | 11:52 | 0:19 | 9:38 | 0:27 | 0:31 | 0:24 | 7:14 | 0:18 |
| android-aar | Linux | 21:16 | 6:36 | 13:19 | 6:49 | 10:33 | 5:50 | 0:03 | 5:13 | 16:21 | 6:19 |
| attach Android + iOS to the release | Linux | 0:03 | 12:21 | 21:46 | 14:57 | 1:18 | 17:30 | 0:03 | 14:34 | 0:33 | 18:42 |
| publish to pypi | Linux | 1:33 | 1:45 | 22:15 | 0:47 | 5:09 | 1:00 | 0:19 | 1:14 | 0:49 | 1:48 |

## 0.7.2, 2026-12-24

| Step | Time |
|---|---|
| Release branch merged (#677) | 16:17:51 |
| Tag pushed, by the owner | 16:32:20 |
| First job started | 16:32:25 |
| `wheel (macos-arm64)` cancelled without having run | 16:47:54 |
| Last of the other wheels finished | 17:07:32 |
| Three wheels on PyPI, by the job that uploads what has finished | 17:08:44 to 17:08:57 |
| `ios-xcframework` failed: the Mac ran out of memory while linking | 17:11:32 |
| Release assets on the release: four, without the framework | 17:30:59 |
| `wheel (macos-arm64)`, second attempt | 17:43:54 to 17:51:37 |
| The other two wheels on PyPI | 17:55:53, 17:55:55 |
| `publish to pypi` ended red, all five wheels being up | 17:56:00 |

The framework had not been built before the tag (step 5), so the publish run linked it for both targets in one process.
Since then `publish.yml` links each target in a job of its own (`ios-link`), puts the two together on Linux
(`ios-xcframework`) and checks both slices and the version in them (`packaging/check_xcframework.py`). `publish to pypi`
asked the index within five seconds of the last upload, before it listed the new files; the check now waits for the files of
its own upload (`check_universal_wheel.py --uploaded`).

## Sources

- 0.6.9: tag `v0.6.9` at `5c369f55`; publish run 49088110165; prebuilt `shared-03ee485da599675f.xcframework.zip`.
- 0.6.10: tag `v0.6.10` at `461abc2c`; publish run 49159209275; prebuilt `shared-52a6672b4c0ca5a7.xcframework.zip`.
- 0.6.11: tag `v0.6.11` at `a36a86d4`; gate run 49187709004; publish run 49192974557; prebuilt
  `shared-e2f5fbae742d8298.xcframework.zip`.
- 0.6.12: tag `v0.6.12` at `76011649`; gate run 49309491841; publish run 49319377547 (two attempts); prebuilt
  `shared-8ab9e6b69f61d1cc.xcframework.zip`.
- 0.6.13: tag `v0.6.13` at `af160f4a`; gate run 49474781160; publish run 49481028685; prebuilt
  `shared-ba67a2021d7827b9.xcframework.zip`.
- 0.7.2: tag `v0.7.2` at `d05b4ab0`; publish run 51625545815 (two attempts); framework key `925e5f9b6b7c956b`; the
  harness's run on Linux, Windows and Android 51631876205.
