# URGENT: Safe integration into the merging branches

Development is the gameplay source, not a replacement for platform branches. Before integrating any change, fetch origin and inspect the current tips and actual merge bases. Compare both sides independently (git merge-base, git log BASE..TIP, git diff BASE TIP). Do not assume the original divergence point is still current.

| Production platform source | Integration target |
| --- | --- |
| android | merging |
| windows and windows-draw-shims | merging-windows |
| ovr-android | merging-ovr-android |
| ovr-desktop | merging-ovr-desktop |

For each target compare development, the corresponding production source(s), and the existing integration branch. Account for changes on all sides, including earlier integrations and reverts. Preserve development gameplay and fixes AND platform-specific rendering, input, services, networking, packaging and CI from the production branches. Do not blindly choose ours/theirs, overwrite whole shared files, or merge every platform into one tree. Keep merging Android-only (including relay and dedicated server); keep Windows, Quest/Android XR and PCVR engines separate. Review shared Java changes semantically and port only relevant platform changes. Preserve save conversion, original backups, multiplayer protocol compatibility and dedicated server support; coordinate any schema/protocol changes across targets.

Work on a temporary integration branch or worktree for each target, review diffs and conflicts, run relevant unit tests, multiplayer/relay smoke tests, native builds and packaging checks. Verify artifact names and CI branch triggers, and retain transient network retries without hiding real failures. Test older saves and cross-platform multiplayer before release. Document merge bases, decisions, unresolved conflicts and test results. Push reviewed changes to the corresponding merging branches only; do not force-push or modify production branches without explicit approval. Never commit credentials or generated build artifacts.

## Required GitHub Actions cleanup

After integration and promotion, prune older Actions workflow runs on android, windows, ovr-android, ovr-desktop, merging, merging-windows, merging-ovr-android and merging-ovr-desktop. Keep every workflow run associated with the latest commit on each branch (including both Android and relay builds). Verify the current remote head before deleting runs. Do not delete active runs, Git commits, branches, releases or workflow definitions. Older run logs and artifacts are permanently removed; preserve any needed diagnostics before pruning. Leave development and unrelated branches alone. Repeat this cleanup after future integrations.
