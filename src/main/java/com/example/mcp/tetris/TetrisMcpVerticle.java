package com.example.mcp.tetris;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpStatelessSyncServer;
import io.modelcontextprotocol.spec.McpSchema;
import io.vertx.core.AbstractVerticle;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.handler.BodyHandler;

/**
 * Eclipse Vert.x 5.2.4 verticle that exposes the stateless Tetris MCP server over HTTP {@code POST /mcp}.
 */
public final class TetrisMcpVerticle extends AbstractVerticle {

  private static final int DEFAULT_PORT = 8080;
  private McpStatelessSyncServer mcpServer;

  /**
   * Application entry point that deploys {@link TetrisMcpVerticle}.
   *
   * @param args command-line arguments (unused)
   */
  public static void main(String[] args) {
    Vertx vertx = Vertx.vertx();
    vertx
      .deployVerticle(new TetrisMcpVerticle())
      .onSuccess(id -> System.out.println("Tetris MCP server deployed: " + id))
      .onFailure(Throwable::printStackTrace);
  }

  /**
   * Initializes the cryptographic codec, Tetris engine, stateless MCP server, and Vert.x HTTP router.
   *
   * @param startPromise promise completed once the HTTP server is listening
   */
  @Override
  public void start(Promise<Void> startPromise) {
    StateTokenCodec codec = StateTokenCodec.fromEnvOrRandom();
    TetrisEngine engine = new TetrisEngine();
    McpJsonMapper jsonMapper = McpJsonDefaults.getMapper();
    TetrisTools tools = new TetrisTools(engine, codec, jsonMapper);

    VertxStatelessMcpTransport transport = new VertxStatelessMcpTransport(
      vertx,
      jsonMapper
    );

    this.mcpServer = McpServer.sync(transport)
      .serverInfo("tetris-stateless-mcp", "1.0.0")
      .capabilities(McpSchema.ServerCapabilities.builder().tools(false).build())
      .tools(tools.specifications())
      .build();

    Router router = Router.router(vertx);
    router.route().handler(BodyHandler.create());
    router.post("/mcp").handler(transport::handleHttpRequest);
    router
      .get("/health")
      .handler(ctx -> ctx.response().setStatusCode(200).end("OK"));

    int port = Integer.parseInt(
      System.getenv().getOrDefault("PORT", String.valueOf(DEFAULT_PORT))
    );
    vertx
      .createHttpServer()
      .requestHandler(router)
      .listen(port)
      .onSuccess(server -> {
        System.out.println(
          "Stateless Tetris MCP listening on http://localhost:" +
            server.actualPort() +
            "/mcp"
        );
        startPromise.complete();
      })
      .onFailure(startPromise::fail);
  }

  /**
   * Closes the MCP server cleanly when the verticle undeploys.
   *
   * @param stopPromise completion promise
   */
  @Override
  public void stop(Promise<Void> stopPromise) {
    if (mcpServer != null) {
      mcpServer.closeGracefully();
    }
    stopPromise.complete();
  }
}
