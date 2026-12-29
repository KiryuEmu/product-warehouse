package com.productwarehouse.shareimport.dto;

/**
 * Outcome of reading a product shared in text form.
 *
 * <p>These are domain outcomes rather than transport errors. A successful HTTP
 * call may therefore carry a non-success status so both the web dialog and a
 * future messaging entry point can show a precise, actionable next step.</p>
 */
public enum ShareImportStatus {
    /** A product candidate was read and is ready for the operator to review. */
    RESOLVED,
    /** Input does not contain a usable public product address. */
    INVALID_LINK,
    /** The text is a WeChat mini-program card/token and must not be fetched. */
    NEEDS_PUBLIC_LINK,
    /** Platform needs a valid server-side session or authorization. */
    NEEDS_AUTH,
    /** A public web address, but not from a platform supported by this module. */
    UNSUPPORTED_PLATFORM,
    /** Upstream is temporarily unreachable, timed out, or refused the request. */
    CONTENT_UNAVAILABLE,
    /** Upstream responded but its page contract no longer matches. */
    UPSTREAM_CHANGED,
    /** Upstream asked us to slow down. */
    RATE_LIMITED,
    /** The target was rejected by link-safety checks. */
    BLOCKED_UNSAFE_TARGET,
    /** Windows desktop window capture is disabled, not on Windows, or its local helper is unavailable. */
    CAPTURE_DISABLED,
    /** No open WeChat Kuaishou mini-program window was found on this desktop. */
    CAPTURE_WINDOW_NOT_FOUND,
    /** A Kuaishou mini-program window was found, but it is not a recognizable product detail page. */
    CAPTURE_PAGE_NOT_RECOGNIZED,
    /** The local desktop helper failed, timed out, or returned invalid data. */
    CAPTURE_FAILED
}
