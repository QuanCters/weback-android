# Legacy execution routing retired

The owner authorized pstack migration on 2026-12-12. hooks.json intentionally registers no custom execution callbacks. In the primary checkout, execution.py, owner history, transaction receipts, tokens, holds and checkpoint/journal remain historical evidence, not pstack enrollment requirements.

Read AGENTS.md and docs/engineering/pstack-workflow.md. Product verification, independent review, human merge/release and offline/device boundaries still apply.
