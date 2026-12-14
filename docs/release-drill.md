# Client release drill sheet

The steps of a client release in order, with the clock times of the last releases beside them. Times are UTC
(the desk is UTC−6). They are read from the tag, the publish run's jobs, the prebuilt release's asset, PyPI and
the GitHub release. No judgements: the numbers are what happened.

## The drill

| # | Step | Where | Done when |
|---|---|---|---|
| 1 | Everything for the release is on main, or on the release branch | pull requests | the last change is in |
| 2 | Release branch: `VERSION`, the wasm pin, the compat row | a fresh worktree of `origin/main` | `compat/validate.py` and `check_vendoring.py` pass |
| 3 | The release branch's own build is the gate | its merge-back pull request | every job is green on the head |
| 4 | The card export runs on the release tree | `check_csd5.py --export` | it writes its file with 0 failing cards |
| 5 | The iOS framework is built and uploaded | `packaging/build_xcframework_local.sh`, under the build lock | `shared-<key>.xcframework.zip` is on the `xcframework-prebuilt` release |
| 6 | The tag is pushed | `git tag -a vX.Y.Z`, `git push origin vX.Y.Z` | `publish.yml` starts |
| 7 | The publish run: iOS restore, seven wheels, the AAR | `publish.yml` | every build job is green |
| 8 | The release assets are attached | `release-assets` job | the release lists five assets |
| 9 | The wheels are uploaded | `publish to pypi` job | PyPI lists the files |
| 10 | The consumers are told | the agent and server sessions | the tag, what it carries, what was tested |
| 11 | The release branch is merged back | its pull request | merged |

## Clock times

| Step | 0.6.9 | 0.6.10 | 0.6.11 |
|---|---|---|---|
| Last change in | 08:37:45 (#440) | 19:43:28 (#452) | 00:50:44 (a36a86d4) |
| First release commit made | 07:40:58 | 19:43:57 | 23:08:37 (42b68fbe) |
| Release commit that was tagged | 07:40:58 | 19:43:57 | 00:50:44 (a36a86d4) |
| iOS framework uploaded | 08:17:43 | 20:22:32 | 01:37:24 |
| Tag pushed | 08:37:54 | 20:22:53 | 01:37:45 |
| First job started | 08:43:49 | 20:26:11 | 01:41:27 |
| Last build job finished | 09:22:40 | 21:23:50 | 02:23:32 |
| Release assets job finished | 09:18:15, success | 21:19:50, failure | 02:13:03, success |
| Release assets on the release | 09:18:07 | 21:36:27, attached by hand | 02:12:53 |
| PyPI upload job started | 09:24:13 | 21:46:06 | 02:28:41 |
| Wheels on PyPI | 09:25:07 | 21:46:46 | 02:29:33 |
| Merge-back opened | 09:28:32 (#442) | 21:48:59 (#463) | 23:08:55 (#467) |
| Merge-back merged | 15:43:42 | 22:46:09 | 02:31:03 |

For 0.6.11 the merge-back pull request was opened before the tag and was the release branch's gate. Three changes
came onto the branch after its first release commit: the trust chip fix (#466, merged in at 23:20), the owner's
on-device ruling (43d94713 and the translate lane's eef451ef), and the background gate (d97ad3c3, and a36a86d4).
Each moved the iOS framework key, so the framework was built three times; the first two builds were stopped before
they finished.

## Durations

| Interval | 0.6.9 | 0.6.10 | 0.6.11 |
|---|---|---|---|
| First release commit → tag | 56 min 56 s | 38 min 56 s | 2 h 29 min 8 s |
| Tagged release commit → framework uploaded | 36 min 45 s | 38 min 35 s | 46 min 40 s |
| Framework uploaded → tag | 20 min 11 s | 21 s | 21 s |
| Tag → first job started | 5 min 55 s | 3 min 18 s | 3 min 42 s |
| Tag → last build job finished | 44 min 46 s | 60 min 57 s | 45 min 47 s |
| Tag → release assets on the release | 40 min 13 s | 73 min 34 s | 35 min 8 s |
| Tag → wheels on PyPI | 47 min 13 s | 83 min 53 s | 51 min 48 s |
| First release commit → wheels on PyPI | 1 h 44 min 9 s | 2 h 2 min 49 s | 3 h 20 min 56 s |
| Merge-back opened → merged | 6 h 15 min 10 s | 57 min 10 s | 3 h 22 min 8 s |

## The publish run, job by job

Wait is from the job being created to a runner starting it. Run is from start to finish.

| Job | Runner | 0.6.9 wait | 0.6.9 run | 0.6.10 wait | 0.6.10 run | 0.6.11 wait | 0.6.11 run |
|---|---|---|---|---|---|---|---|
| ios-xcframework (restores the upload) | macOS | 5:51 | 2:43 | 3:13 | 2:56 | 4:25 | 2:40 |
| wheel (windows-x86_64) | Windows | 17:55 | 8:53 | 3:38 | 8:12 | 12:16 | 8:59 |
| wheel (macos-arm64) | macOS | 18:49 | 7:50 | 37:39 | 9:05 | 11:22 | 9:47 |
| wheel (macos-x86_64) | macOS | 25:43 | 9:23 | 4:58 | 10:31 | 3:35 | 13:44 |
| wheel (linux-x86_64) | Linux | 22:42 | 22:00 | 41:04 | 19:48 | 9:38 | 36:02 |
| wheel (wasm) | Linux | 10:18 | 22:17 | 19:56 | 21:49 | 10:35 | 23:42 |
| wheel (universal) | Linux | 25:47 | 0:20 | 11:52 | 0:19 | 9:38 | 0:27 |
| android-aar | Linux | 21:16 | 6:36 | 13:19 | 6:49 | 10:33 | 5:50 |
| attach Android + iOS to the release | Linux | 0:03 | 12:21 | 21:46 | 14:57 | 1:18 | 17:30 |
| publish to pypi | Linux | 1:33 | 1:45 | 22:15 | 0:47 | 5:09 | 1:00 |

## Sources

- 0.6.9: tag `v0.6.9` at `5c369f55`; publish run 49088110165; prebuilt `shared-03ee485da599675f.xcframework.zip`.
- 0.6.10: tag `v0.6.10` at `461abc2c`; publish run 49159209275; prebuilt `shared-52a6672b4c0ca5a7.xcframework.zip`.
- 0.6.11: tag `v0.6.11` at `a36a86d4`; gate run 49187709004; publish run 49192974557; prebuilt
  `shared-e2f5fbae742d8298.xcframework.zip`.
