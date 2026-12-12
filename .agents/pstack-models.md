# pstack project model configuration
# defaults: 3
# budget: inherit current session reasoning; no new allocation
# Project adaptation: explicitly loaded by AGENTS.md; takes precedence over upstream global defaults.
feature, refactoring: inherit-parent
bug-fix: inherit-parent
perf-issue: inherit-parent
hillclimb: inherit-parent
judgment and prose: inherit-parent
arena runners: inherit-parent, inherit-parent
arena cross-judge pool: inherit-parent
swarm workers: inherit-parent
interrogate reviewers: inherit-parent, inherit-parent
# Cross-vendor judging is unavailable with inheritance. Disclose this limitation; do not invent model diversity.
