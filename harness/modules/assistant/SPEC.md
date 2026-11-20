# Assistant Harness Spec

## Scope

This Harness protects the Assistant business flow. It does not test UI rendering, browser behavior, or real model quality.

## Core Business Details

### Chat Flow

- Save the user message before running memory extraction or Agent execution.
- Call the Assistant Agent only when the current turn should produce a real answer.
- Save the assistant reply after Agent execution or confirmation-question generation.
- Reject invalid tool-mode combinations before invoking downstream services.

### Runtime Memory

- Explicit memory replacement must update runtime memory and keep the current user request as the effective request.
- Ambiguous memory replacement must ask for confirmation and must not call the main Assistant Agent in that turn.
- Confirming a pending replacement must apply the pending value and resume the original user request.
- Rejecting a pending replacement must clear pending state and must not overwrite the existing active memory value.
- Runtime memory context must be injected before compact summary and session memory, so newer explicit preferences override stale summaries.

### Knowledge Base Search

- `KB_SEARCH` requires `groupId`.
- `CHAT` must not accept `groupId`.
- Knowledge-base answers must go through the Agent/Tool path, not a hard-coded service branch.
- Group readability must be checked before querying group-scoped knowledge.

### Streaming

- Streaming must emit a start event before deltas and a done event at the end.
- Confirmation-question turns must emit the confirmation answer and must not call the Agent.
- The saved assistant message must match the final stream result.

### V6.1 Model Platform Compatibility

- Model selection and personal-instruction resolution apply only to subsequent Assistant turns and must not bypass runtime-memory processing or `KB_SEARCH` Tool rules.
- A session turn remains mutually exclusive even when it resolves a governed model at runtime.
- Each physical model invocation is ledgered by the governed runtime; the ledger must not store the complete prompt or reply.
- Model admission or cancellation failures must not turn a confirmation-only memory turn into an Agent invocation.

## Positive Cases

- Normal chat saves user message, calls Agent once, saves assistant reply, and returns the reply.
- Explicit runtime memory change updates active memory and continues the current request.
- Pending runtime memory confirmation applies the pending value and resumes the original request.
- Runtime memory block is injected before stale summary memory.

## Negative Cases

- Ambiguous runtime memory change asks for confirmation and does not call Agent.
- Runtime memory rejection clears pending state and keeps the old active value.
- `CHAT` with `groupId` is rejected.
- `KB_SEARCH` without `groupId` is rejected.

## Side-Effect Invariants

- Confirmation replies are saved as assistant messages.
- The Agent is not called on confirmation-question turns.
- Runtime state changes use the existing context version update path.
- Invalid or cancelled memory changes must not pollute active runtime memory.


### Knowledge Task Agent (phase 1)

- `AGENT` requires a readable group and uses server-owned user/session/group tool context.
- Preserve the current turn's complete assistant/tool pairs across model iterations.
- Tools may list documents, search multiple queries, read bounded ready-document chunks and generate report drafts.
- Each turn admits at most 12 tool calls. Identical successful operations reuse their result; cancelled turns reject further tools.
- Report references must match evidence IDs read in this turn and current group documents; reports are private and never implicitly ingested.
- SSE `tool` events expose execution metadata, not hidden reasoning. Successful assistant messages persist steps, citations and report IDs.
- Report downloads require the current business user to own the report/session and still hold group read access.
- Existing `CHAT` and single-search `KB_SEARCH` semantics remain unchanged.


### Knowledge Task Agent (phase 2)

- Persist per-request task state, usage estimates, tool events and partial report associations.
- Enforce model/tool/estimated-token budgets and a total execution deadline before further model or tool operations.
- Cancellation is scoped to the authenticated business user and request ID; a durable early cancellation must prevent subsequent execution.
- Report publication requires an explicit unexpired approval bound to the actor, report, target group, filename and content version.
- Recheck OWNER permission and serialize publication against membership revocation and duplicate submissions.
- Repeated/concurrent approvals create at most one document per report; a failed transaction compensates its uncommitted object.
- Completed publications return the original document ID; deleting the document must not cause implicit republishing.
- On service restart mark abandoned RUNNING tasks interrupted; do not claim execution checkpoint recovery.
