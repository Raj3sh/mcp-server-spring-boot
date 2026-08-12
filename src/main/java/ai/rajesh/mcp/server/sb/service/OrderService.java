package ai.rajesh.mcp.server.sb.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import ai.rajesh.mcp.server.sb.domain.OrderDetails;
import ai.rajesh.mcp.server.sb.domain.RefundResult;

/**
 * Business logic for the Order MCP Server, exposed to MCP clients as callable tools.
 *
 * <p>Each {@code @Tool} method becomes a tool that a remote AI client can discover and
 * invoke over SSE. The {@code description} text is what the client's LLM reads to decide
 * <em>when</em> to call the tool, so it is written to be unambiguous.
 */
@Service
public class OrderService {

    // In-memory sample catalog standing in for a real order repository.
    private final Map<String, OrderDetails> orders = new ConcurrentHashMap<>(Map.of(
            "A100", new OrderDetails("A100", "SHIPPED", 249.99),
            "A200", new OrderDetails("A200", "PROCESSING", 89.50),
            "A300", new OrderDetails("A300", "DELIVERED", 15.00)));

    @Tool(description = """
            Retrieve the current details of a customer's order by its order ID. \
            Returns the order status (one of SHIPPED, PROCESSING, DELIVERED) and the \
            order amount. Use this to answer questions about where an order is or what \
            it cost.""")
    public OrderDetails getOrderDetails(
            @ToolParam(description = "The unique order identifier, e.g. 'A100'.") String orderId) {

        OrderDetails details = orders.get(orderId);
        if (details == null) {
            return new OrderDetails(orderId, "NOT_FOUND", 0.0);
        }
        return details;
    }

    @Tool(description = """
            Issue a refund for a given order and reason. Processes the refund and returns \
            whether it succeeded along with a human-readable confirmation message. Only \
            call this when the customer has explicitly requested a refund.""")
    public RefundResult issueRefund(
            @ToolParam(description = "The unique order identifier to refund, e.g. 'A100'.") String orderId,
            @ToolParam(description = "The reason for the refund, e.g. 'Item arrived damaged'.") String reason) {

        OrderDetails details = orders.get(orderId);
        if (details == null) {
            return new RefundResult(orderId, false, "No order found for id " + orderId + "; nothing to refund.");
        }
        if ("DELIVERED".equals(details.status()) || "SHIPPED".equals(details.status())
                || "PROCESSING".equals(details.status())) {
            return new RefundResult(orderId, true,
                    "Refund of %.2f issued for order %s. Reason: %s".formatted(details.amount(), orderId, reason));
        }
        return new RefundResult(orderId, false, "Order " + orderId + " is not eligible for a refund.");
    }
}
