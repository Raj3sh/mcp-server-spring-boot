package ai.rajesh.mcp.server.sb.config;

import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import ai.rajesh.mcp.server.sb.service.OrderService;

/**
 * Publishes the {@link OrderService} {@code @Tool} methods to the MCP server.
 *
 * <p>The MCP server auto-configuration (from spring-ai-starter-mcp-server-webflux)
 * discovers every {@link ToolCallbackProvider} bean and exposes the tools it carries
 * over the SSE endpoint. {@link MethodToolCallbackProvider} scans the given objects for
 * {@code @Tool}-annotated methods and turns each into an MCP tool.
 */
@Configuration
public class ToolConfig {

    @Bean
    public ToolCallbackProvider orderTools(OrderService orderService) {
        return MethodToolCallbackProvider.builder()
                .toolObjects(orderService)
                .build();
    }
}
