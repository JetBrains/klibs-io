package io.klibs.integration.mcp.configuration

import io.klibs.integration.mcp.tool.LoggingToolCallback
import io.klibs.integration.mcp.tool.McpPackageTool
import io.klibs.integration.mcp.tool.McpProjectSearchTool
import io.klibs.integration.mcp.tool.McpProjectTagTool
import org.springframework.ai.tool.ToolCallbackProvider
import org.springframework.ai.tool.method.MethodToolCallbackProvider
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class McpServerConfiguration {

    @Bean
    fun mcpToolCallbackProvider(
        mcpPackageTool: McpPackageTool,
        mcpProjectSearchTool: McpProjectSearchTool,
        mcpProjectTagTool: McpProjectTagTool,
    ): ToolCallbackProvider {
        val delegate = MethodToolCallbackProvider.builder()
            .toolObjects(mcpPackageTool, mcpProjectSearchTool, mcpProjectTagTool)
            .build()
        return ToolCallbackProvider {
            delegate.toolCallbacks.map { LoggingToolCallback(it) }.toTypedArray()
        }
    }
}