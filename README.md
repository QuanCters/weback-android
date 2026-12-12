# WeBack Android Application

**Modern, Secure, Clean-Room Android Client for Smart Robot Vacuums**

[![Verification Status](https://img.shields.io/badge/verification-INIT--001%20Proposed-yellow.svg)](policies/quality-gates.md)
[![Engineering Playbook](https://img.shields.io/badge/playbook-SDD%202.0-blue.svg)](specs/constitution.md)
[![Architecture](https://img.shields.io/badge/architecture-Clean%20%2B%20MVI%20%2B%20Compose-green.svg)](specs/tech-stack.md)

---

## 1. Overview

WeBack Android is a modern, high-performance, and secure Android application designed to control Laser SLAM robotic vacuum cleaners. The project is engineered clean-room from the verified technical baseline established by the reverse engineering of WeBack 6.1.7 (`com.yugong.Backome`), eliminating legacy architectural flaws, unencrypted communication pathways, and bloated dependency trees.

## 2. Engineering workflow

Use [pstack workflow](docs/engineering/pstack-workflow.md): Scenario 7 migration, then Scenario 5 for already reverse-engineered and documented features. The source, independent oracles, simulator-first boundaries and quality gates remain in force. See [AGENTS.md](AGENTS.md) for the concise execution contract.

## 3. Current project state

The application and Android verification harness exist. The source candidate preserved for migration is `c7984d6eaff5d1eba9947f3b32c409f0eefebf2c`; its app/test bytes are retained on branch `chore/pstack-migration-c7984d6e`. Full candidate G4/G5 remain unqualified and the former allocation remains NOT_ADMITTED. Targeted R8S-031 technical PASS retains its resource UNVERIFIED/NONPASS classification.

Continue from [pstack handoff](docs/engineering/pstack-handoff.md). Legacy active-owner/session-ID hooks are retired; historical checkpoints and receipts remain evidence. Migration grants no main merge, release or live/device approval.

## 4. Repository Structure

```text
weback-android/
├── .agents/                                 # Pinned pstack skills and project model configuration
├── AGENTS.md                                # Agent execution charter and boundaries
├── README.md                                # Project overview and entry point
├── .gitignore                               # Git hygiene exclusions
├── specs/
│   ├── constitution.md                      # Foundational engineering principles
│   ├── mission.md                           # Product mission, user problems, scope
│   ├── tech-stack.md                        # Technology stack and architectural rules
│   ├── roadmap.md                           # Incremental delivery milestones
│   └── deployment.md                        # Build, artifact, and environment policies
├── docs/
│   ├── reference/
│   │   └── RE_BASELINE.md                   # Frozen reverse-engineering reference data
│   └── engineering/
│       ├── INIT-001_DISCOVERY_CORRECTIONS.md# Resolution of discovery inaccuracies
│       ├── INIT-001_TOOLCHAIN_READINESS.md  # Detailed toolchain audit & remediation
│       ├── INIT-001_REVIEW_REPORT.md        # Independent audit of INIT-001 baseline
│       └── FCT-000_BOOTSTRAP_PROPOSAL.md    # Incremental harness bootstrap design
└── policies/
    ├── risk-tiers.md                        # T0–T4 Risk classification
    ├── quality-gates.md                     # G0–G8 Gate definitions & exit criteria
    └── verification-integrity.md            # Defect-to-regression & anti-tampering policy
```

## 5. Getting started

1. Read [AGENTS.md](AGENTS.md), the [pstack handoff](docs/engineering/pstack-handoff.md), [RE baseline](docs/reference/RE_BASELINE.md), and the applicable approved product contract.
2. Open a new Codex turn in this branch/worktree so `.agents/skills/` is discovered. Invoke `$poteto-mode`; model roles inherit the current session through `.agents/pstack-models.md`.
3. Use `$verify-weback-android` for scoped offline proof and its feature map. Keep simulator, full qualification and hardware evidence distinct.
4. Review the actual validation report before continuing. Use the existing feature index and progress tracker; do not expand product scope.

## 6. License & Legal Notice

This software is developed clean-room. It bundles **zero** proprietary binary code or copyrighted assets from original vendors. All reverse-engineering references are used strictly for interoperability research in accordance with applicable legal frameworks.
