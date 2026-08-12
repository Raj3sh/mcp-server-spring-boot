package ai.rajesh.mcp.server.sb.domain;

public record RefundResult(String orderId, boolean success, String message) {}
