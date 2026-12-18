package com.example.mcp.tetris;

import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.TypeRef;
import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Defines and implements the stateless MCP tools for Tetris:
 * {@code drop_piece}, {@code rotate_piece}, {@code get_gameboard}, and {@code current_piece_type}.
 */
public final class TetrisTools {

  private static final String OUTPUT_SCHEMA_JSON = """
  {
    "type": "object",
    "properties": {
      "gameboard": {
        "type": "string",
        "description": "ASCII rendering of the 20x10 Tetris board ('#' locked, '@' active piece, '.' empty)."
      },
      "current_piece_type": {
        "type": "string",
        "enum": ["I", "O", "T", "S", "Z", "J", "L"],
        "description": "Type of the currently active tetromino."
      },
      "rotation": {
        "type": "integer",
        "description": "Current clockwise rotation index (0-3)."
      },
      "piece_x": {
        "type": "integer",
        "description": "Column offset of the active piece."
      },
      "piece_y": {
        "type": "integer",
        "description": "Row offset of the active piece."
      },
      "score": {
        "type": "integer",
        "description": "Current game score."
      },
      "lines_cleared": {
        "type": "integer",
        "description": "Total lines cleared."
      },
      "turn": {
        "type": "integer",
        "description": "Total turns elapsed."
      },
      "game_over": {
        "type": "boolean",
        "description": "True if the board has topped out."
      },
      "state": {
        "type": "string",
        "description": "Signed Gzip+Base64 state token to pass into the next tool call."
      }
    },
    "required": ["gameboard", "current_piece_type", "score", "game_over", "state"]
  }
  """;

  private static final String STATE_ONLY_INPUT_SCHEMA_JSON = """
  {
    "type": "object",
    "properties": {
      "state": {
        "type": "string",
        "description": "Signed state token from a previous turn. Omit to start a new game."
      }
    }
  }
  """;

  private static final String ROTATE_INPUT_SCHEMA_JSON = """
  {
    "type": "object",
    "properties": {
      "state": {
        "type": "string",
        "description": "Signed state token from the previous turn."
      },
      "direction": {
        "type": "string",
        "enum": ["clockwise", "counterclockwise"],
        "default": "clockwise",
        "description": "Rotation direction (defaults to clockwise)."
      }
    },
    "required": ["state"]
  }
  """;

  private static final String DROP_INPUT_SCHEMA_JSON = """
  {
    "type": "object",
    "properties": {
      "state": {
        "type": "string",
        "description": "Signed state token from the previous turn."
      },
      "delta_x": {
        "type": "integer",
        "default": 0,
        "description": "Horizontal column shift (-9 to +9) applied before dropping."
      },
      "hard_drop": {
        "type": "boolean",
        "default": true,
        "description": "If true, drops the piece to the bottom and locks it; if false, drops 1 row."
      }
    },
    "required": ["state"]
  }
  """;

  private final TetrisEngine engine;
  private final StateTokenCodec codec;
  private final McpJsonMapper jsonMapper;
  private final Map<String, Object> outputSchemaMap;

  /**
   * Constructs the MCP tool factory with the game engine, state codec, and JSON mapper.
   *
   * @param engine     turn-based Tetris engine
   * @param codec      HMAC-SHA256 Gzip/Base64 state codec
   * @param jsonMapper MCP SDK JSON mapper for parsing JSON schemas
   */
  public TetrisTools(
    TetrisEngine engine,
    StateTokenCodec codec,
    McpJsonMapper jsonMapper
  ) {
    this.engine = engine;
    this.codec = codec;
    this.jsonMapper = jsonMapper;
    this.outputSchemaMap = parseSchemaMap(jsonMapper, OUTPUT_SCHEMA_JSON);
  }

  /**
   * Returns all stateless tool specifications to register on the MCP server.
   *
   * @return list of {@link McpStatelessServerFeatures.SyncToolSpecification}
   */
  public List<McpStatelessServerFeatures.SyncToolSpecification> specifications() {
    return List.of(
      buildGetGameboardTool(),
      buildCurrentPieceTypeTool(),
      buildRotatePieceTool(),
      buildDropPieceTool()
    );
  }

  /**
   * Builds the {@code get_gameboard} tool specification.
   *
   * @return tool specification
   */
  private McpStatelessServerFeatures.SyncToolSpecification buildGetGameboardTool() {
    return McpStatelessServerFeatures.SyncToolSpecification.builder()
      .tool(
        McpSchema.Tool.builder(
          "get_gameboard",
          jsonMapper,
          STATE_ONLY_INPUT_SCHEMA_JSON
        )
          .description(
            "Returns the current 20x10 Tetris gameboard and signed state token. Starts a new game if state is omitted."
          )
          .outputSchema(outputSchemaMap)
          .build()
      )
      .callHandler((ctx, req) ->
        executeSafely(() -> {
          GameState state = resolveOrInitState(req.arguments());
          return buildToolResult(state);
        })
      )
      .build();
  }

  /**
   * Builds the {@code current_piece_type} tool specification.
   *
   * @return tool specification
   */
  private McpStatelessServerFeatures.SyncToolSpecification buildCurrentPieceTypeTool() {
    return McpStatelessServerFeatures.SyncToolSpecification.builder()
      .tool(
        McpSchema.Tool.builder(
          "current_piece_type",
          jsonMapper,
          STATE_ONLY_INPUT_SCHEMA_JSON
        )
          .description(
            "Returns the active tetromino type (I, O, T, S, Z, J, L), current gameboard, and state token."
          )
          .outputSchema(outputSchemaMap)
          .build()
      )
      .callHandler((ctx, req) ->
        executeSafely(() -> {
          GameState state = resolveOrInitState(req.arguments());
          return buildToolResult(state);
        })
      )
      .build();
  }

  /**
   * Builds the {@code rotate_piece} tool specification.
   *
   * @return tool specification
   */
  private McpStatelessServerFeatures.SyncToolSpecification buildRotatePieceTool() {
    return McpStatelessServerFeatures.SyncToolSpecification.builder()
      .tool(
        McpSchema.Tool.builder(
          "rotate_piece",
          jsonMapper,
          ROTATE_INPUT_SCHEMA_JSON
        )
          .description(
            "Rotates the active Tetris piece, advances one turn, and returns the updated board and signed state token."
          )
          .outputSchema(outputSchemaMap)
          .build()
      )
      .callHandler((ctx, req) ->
        executeSafely(() -> {
          Map<String, Object> args = req.arguments();
          GameState current = requireValidState(args);
          String dir =
            args != null && args.get("direction") != null
              ? args.get("direction").toString()
              : "clockwise";
          boolean clockwise = !"counterclockwise".equalsIgnoreCase(dir);
          GameState next = engine.rotatePiece(current, clockwise);
          return buildToolResult(next);
        })
      )
      .build();
  }

  /**
   * Builds the {@code drop_piece} tool specification.
   *
   * @return tool specification
   */
  private McpStatelessServerFeatures.SyncToolSpecification buildDropPieceTool() {
    return McpStatelessServerFeatures.SyncToolSpecification.builder()
      .tool(
        McpSchema.Tool.builder("drop_piece", jsonMapper, DROP_INPUT_SCHEMA_JSON)
          .description(
            "Shifts and drops the active Tetris piece, returning the updated board and signed state token."
          )
          .outputSchema(outputSchemaMap)
          .build()
      )
      .callHandler((ctx, req) ->
        executeSafely(() -> {
          Map<String, Object> args = req.arguments();
          GameState current = requireValidState(args);
          int deltaX = 0;
          if (args != null && args.get("delta_x") instanceof Number n) {
            deltaX = Math.max(-9, Math.min(9, n.intValue()));
          }
          boolean hardDrop =
            args == null || !(args.get("hard_drop") instanceof Boolean b) || b;
          GameState next = engine.dropPiece(current, deltaX, hardDrop);
          return buildToolResult(next);
        })
      )
      .build();
  }

  /**
   * Parses a JSON Schema string into a {@code Map<String, Object>} using {@link McpJsonMapper}.
   *
   * @param mapper     MCP JSON mapper
   * @param schemaJson raw JSON schema string
   * @return parsed schema map
   */
  private static Map<String, Object> parseSchemaMap(
    McpJsonMapper mapper,
    String schemaJson
  ) {
    try {
      return mapper.readValue(
        schemaJson,
        new TypeRef<Map<String, Object>>() {}
      );
    } catch (IOException e) {
      throw new IllegalStateException("Failed to parse JSON schema", e);
    }
  }

  /**
   * Decodes an existing state token if supplied, or initializes a new game when omitted.
   *
   * @param args tool argument map
   * @return verified or newly initialized {@link GameState}
   */
  private GameState resolveOrInitState(Map<String, Object> args) {
    if (
      args == null ||
      args.get("state") == null ||
      args.get("state").toString().isBlank()
    ) {
      return engine.newGame();
    }
    return codec.decode(args.get("state").toString());
  }

  /**
   * Requires and validates a non-empty {@code state} token from tool arguments.
   *
   * @param args tool argument map
   * @return verified {@link GameState}
   */
  private GameState requireValidState(Map<String, Object> args) {
    if (args == null || args.get("state") == null) {
      throw new IllegalArgumentException(
        "Missing required 'state' token argument."
      );
    }
    return codec.decode(args.get("state").toString());
  }

  /**
   * Formats a {@link GameState} into an MCP {@link McpSchema.CallToolResult} containing both
   * structured JSON output and human-readable text.
   *
   * @param state game state to return
   * @return structured MCP tool result
   */
  private McpSchema.CallToolResult buildToolResult(GameState state) {
    String renderedBoard = engine.renderBoard(state);
    String nextToken = codec.encode(state);
    Map<String, Object> structured = new LinkedHashMap<>();
    structured.put("gameboard", renderedBoard);
    structured.put("current_piece_type", state.activePiece().name());
    structured.put("rotation", state.rotation());
    structured.put("piece_x", state.pieceX());
    structured.put("piece_y", state.pieceY());
    structured.put("score", state.score());
    structured.put("lines_cleared", state.linesCleared());
    structured.put("turn", state.turn());
    structured.put("game_over", state.gameOver());
    structured.put("state", nextToken);
    String summary = String.format(
      "Piece: %s | Score: %d | Lines: %d | Turn: %d | Game Over: %b%n%s%nState Token: %s",
      state.activePiece().name(),
      state.score(),
      state.linesCleared(),
      state.turn(),
      state.gameOver(),
      renderedBoard,
      nextToken
    );
    return McpSchema.CallToolResult.builder()
      .addTextContent(summary)
      .structuredContent(structured)
      .isError(false)
      .build();
  }

  /**
   * Wraps tool execution to return clean MCP tool error responses when signature verification fails.
   *
   * @param action tool execution supplier
   * @return successful or error {@link McpSchema.CallToolResult}
   */
  private McpSchema.CallToolResult executeSafely(
    java.util.function.Supplier<McpSchema.CallToolResult> action
  ) {
    try {
      return action.get();
    } catch (IllegalArgumentException e) {
      return McpSchema.CallToolResult.builder()
        .addTextContent("State verification error: " + e.getMessage())
        .isError(true)
        .build();
    }
  }
}
