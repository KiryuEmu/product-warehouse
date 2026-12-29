package com.productwarehouse.agent;

/** Expected protocol/control error carrying an HTTP-like status and stable machine code. */
public class AgentException extends RuntimeException {
    private final int status;
    private final String code;

    public AgentException(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public int status() { return status; }
    public String code() { return code; }

    public static AgentException badRequest(String message) { return new AgentException(400, "BAD_REQUEST", message); }
    public static AgentException unauthorized(String message) { return new AgentException(401, "UNAUTHORIZED", message); }
    public static AgentException forbidden(String message) { return new AgentException(403, "FORBIDDEN", message); }
    public static AgentException notFound(String message) { return new AgentException(404, "NOT_FOUND", message); }
    public static AgentException conflict(String message) { return new AgentException(409, "CONFLICT", message); }
    public static AgentException upstream(String message) { return new AgentException(502, "PEER_UNAVAILABLE", message); }
    public static AgentException unavailable(String message) { return new AgentException(503, "NOT_INITIALIZED", message); }
}
