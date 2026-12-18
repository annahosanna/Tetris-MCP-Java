package com.example.mcp.tetris;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpStatelessServerHandler;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpStatelessServerTransport;
import io.vertx.core.Vertx;
import io.vertx.ext.web.RoutingContext;
import reactor.core.publisher.Mono;

/**
 * Bridges Eclipse Vert.x 5 {@link RoutingContext} HTTP POST requests to the MCP 2.2.1
 * {@link McpStatelessServerHandler} without keeping server-side sessions.
 */
public final class VertxStatelessMcpTransport
  implements McpStatelessServerTransport
{

  private final Vertx vertx;
  private final McpJsonMapper jsonMapper;
  private volatile McpStatelessServerHandler mcpHandler;

  /**
   * Constructs a stateless Vert.x HTTP transport adapter.
   *
   * @param vertx      active Vert.x instance
   * @param jsonMapper MCP SDK JSON mapper
   */
  public VertxStatelessMcpTransport(Vertx vertx, McpJsonMapper jsonMapper) {
    this.vertx = vertx;
    this.jsonMapper = jsonMapper;
  }

  /**
   * Registers the MCP SDK stateless handler during server initialization.
   *
   * @param handler the MCP stateless request dispatcher
   */
  @Override
  public void setMcpHandler(McpStatelessServerHandler handler) {
    this.mcpHandler = handler;
  }

  /**
   * Gracefully closes the transport.
   *
   * @return an empty completion {@link Mono}
   */
  @Override
  public Mono<Void> closeGracefully() {
    return Mono.empty();
  }

  /**
   * Handles an incoming HTTP POST JSON-RPC request on {@code /mcp} by executing the MCP handler
   * on a Vert.x worker thread and writing back the JSON-RPC response.
   *
   * @param ctx Vert.x HTTP routing context
   */
  public void handleHttpRequest(RoutingContext ctx) {
    if (mcpHandler == null) {
      ctx.response().setStatusCode(503).end("MCP handler not initialized");
      return;
    }

    String rawBody = ctx.body().asString();
    if (rawBody == null || rawBody.isBlank()) {
      ctx.response().setStatusCode(400).end("Empty JSON-RPC request body");
      return;
    }

    vertx
      .executeBlocking(() -> {
        McpSchema.JSONRPCMessage incoming = McpSchema.deserializeJsonRpcMessage(
          jsonMapper,
          rawBody
        );
        if (incoming instanceof McpSchema.JSONRPCRequest request) {
          McpSchema.JSONRPCResponse response = mcpHandler
            .handleRequest(McpTransportContext.EMPTY, request)
            .block();
          return response != null
            ? jsonMapper.writeValueAsString(response)
            : null;
        }
        if (incoming instanceof McpSchema.JSONRPCNotification notification) {
          mcpHandler
            .handleNotification(McpTransportContext.EMPTY, notification)
            .block();
          return null;
        }
        throw new IllegalArgumentException(
          "Unsupported JSON-RPC message type: " +
            incoming.getClass().getSimpleName()
        );
      })
      .onSuccess(responseJson -> {
        if (responseJson == null) {
          ctx.response().setStatusCode(202).end();
        } else {
          ctx
            .response()
            .putHeader("Content-Type", "application/json")
            .setStatusCode(200)
            .end(responseJson);
        }
      })
      .onFailure(err -> {
        ctx
          .response()
          .putHeader("Content-Type", "application/json")
          .setStatusCode(500)
          .end("{\"error\":\"" + sanitizeError(err.getMessage()) + "\"}");
      });
  }

  /**
   * Escapes quotes and newlines in error strings for safe JSON embedding.
   *
   * @param msg raw exception message
   * @return sanitized string
   */
  private static String sanitizeError(String msg) {
    if (msg == null) {
      return "Internal server error";
    }
    return msg.replace("\"", "'").replace("\n", " ").replace("\r", " ");
  }
}
