// A synchronous QA request may run query planning, answering and output repair.
// Default server governance permits up to five minutes per model invocation.
// Cover all three stages plus retrieval/persistence overhead, rather than the
// shared HTTP client's 15-second deadline. Server failures still return early.
export const QA_REQUEST_TIMEOUT_MS = 16 * 60 * 1000
export const QA_PROXY_TIMEOUT_MS = QA_REQUEST_TIMEOUT_MS + 30 * 1000
