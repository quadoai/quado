---
description: Run every Quado conversation suite and compare with the last release
---
Run `BASE=$(git describe --tags --abbrev=0) tools/quado-suites.sh` in the background and wait for it.
Report one line per suite, then list outputs that differ from the base and read each difference:
say which are real changes, which are date artefacts (they fail on the base too), and fix real regressions
before anything else. New behaviour gets a conversation in `tools/quado-talk.txt`.
