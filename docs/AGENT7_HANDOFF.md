# Agent 7 handoff (QA and security)
Status: see TESTING.md. Nothing Kotlin was compiled.

## For Agent 8
1. Push, run the CI workflow, fix compile/test errors from the report artifact.
2. Run native-smoke.yml with a real model, then the phone checklist in TESTING.md.
3. Fix Regenerate losing the old answer; add ReplyGenerator tests (persistence, cancel, offline-only, image refusal).
4. Review the Compose screens, voice and Keystore code, which Agent 7 did not review line by line.
5. Add a Gradle wrapper.
