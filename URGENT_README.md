# URGENT: Safe integration into the merging branches

## Milestone-only integration — mandatory for AI agents

Routine development must stay on `development`. Do not automatically merge, synchronize, or promote changes to the merging or main platform branches after individual commits, fixes, features, or completed tasks. Cross-branch integration must happen only after a major development milestone has been reached and the human user explicitly requests or approves that integration. The user decides what qualifies as a major milestone; an AI agent must not infer approval from progress or successful tests. Until then, continue working on `development` and report milestone readiness without initiating merges. Approval to integrate into the merging branches is not approval to promote into the main platform branches; obtain explicit approval for promotion separately.

Development is the gameplay source, not a replacement for platform branches. Before integrating any change, fetch origin and inspect the current tips and actual merge bases. Compare both sides independently (git merge-base, git log BASE..TIP, git diff BASE TIP). Do not assume the original divergence point is still current.

| Production platform source | Integration target |
| --- | --- |
| android | merging |
| windows and windows-draw-shims | merging-windows |
| ovr-android | merging-ovr-android |
| ovr-desktop | merging-ovr-desktop |

For each target compare development, the corresponding production source(s), and the existing integration branch. Account for changes on all sides, including earlier integrations and reverts. Preserve development gameplay and fixes AND platform-specific rendering, input, services, networking, packaging and CI from the production branches. Do not blindly choose ours/theirs, overwrite whole shared files, or merge every platform into one tree. Keep merging Android-only (including relay and dedicated server); keep Windows, Quest/Android XR and PCVR engines separate. Review shared Java changes semantically and port only relevant platform changes. Preserve save conversion, original backups, multiplayer protocol compatibility and dedicated server support; coordinate any schema/protocol changes across targets.

Work on a temporary integration branch or worktree for each target, review diffs and conflicts, run relevant unit tests, multiplayer/relay smoke tests, native builds and packaging checks. Verify artifact names and CI branch triggers, and retain transient network retries without hiding real failures. Test older saves and cross-platform multiplayer before release. Document merge bases, decisions, unresolved conflicts and test results. Push reviewed changes to the corresponding merging branches only; do not force-push or modify production branches without explicit approval. Never commit credentials or generated build artifacts.
