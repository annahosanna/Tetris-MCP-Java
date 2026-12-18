package com.example.mcp.tetris;

/**
 * Pure, deterministic, turn-based Tetris rules engine.
 * Every method consumes an immutable {@link GameState} and produces a new {@link GameState}.
 */
public final class TetrisEngine {

  private static final int[] KICK_OFFSETS = { 0, -1, 1, -2, 2 };

  /**
   * Creates a fresh Tetris game with an empty 20x10 board and a spawned piece.
   *
   * @return initial {@link GameState}
   */
  public GameState newGame() {
    int[][] emptyBoard = new int[GameState.ROWS][GameState.COLS];
    Tetromino first = Tetromino.random();
    int spawnX = (GameState.COLS - first.matrix(0)[0].length) / 2;
    return new GameState(emptyBoard, first, 0, spawnX, 0, 0, 0, 0, false);
  }

  /**
   * Rotates the active piece clockwise (or counter-clockwise) using basic wall kicks,
   * then advances gravity by one row if possible.
   *
   * @param state     current game state
   * @param clockwise {@code true} for 90-degree clockwise rotation, {@code false} for counter-clockwise
   * @return updated {@link GameState}
   */
  public GameState rotatePiece(GameState state, boolean clockwise) {
    if (state.gameOver()) {
      return state;
    }

    int targetRotation = Math.floorMod(
      state.rotation() + (clockwise ? 1 : -1),
      4
    );
    int rotatedX = state.pieceX();
    int finalRotation = state.rotation();

    for (int dx : KICK_OFFSETS) {
      if (
        isValidPosition(
          state.board(),
          state.activePiece(),
          targetRotation,
          state.pieceX() + dx,
          state.pieceY()
        )
      ) {
        rotatedX = state.pieceX() + dx;
        finalRotation = targetRotation;
        break;
      }
    }

    GameState rotated = new GameState(
      state.board(),
      state.activePiece(),
      finalRotation,
      rotatedX,
      state.pieceY(),
      state.score(),
      state.linesCleared(),
      state.turn() + 1,
      false
    );

    return applyGravityStep(rotated);
  }

  /**
   * Moves the active piece horizontally (if requested) and either drops it one row
   * or hard-drops it to the lowest valid row and locks it in place.
   *
   * @param state    current game state
   * @param deltaX   horizontal shift to apply before dropping (clamped to valid moves)
   * @param hardDrop {@code true} to drop immediately to the bottom and lock; {@code false} for a 1-row soft drop
   * @return updated {@link GameState}
   */
  public GameState dropPiece(GameState state, int deltaX, boolean hardDrop) {
    if (state.gameOver()) {
      return state;
    }

    int currentX = state.pieceX();
    int step = Integer.compare(deltaX, 0);
    int remaining = Math.abs(deltaX);
    while (
      remaining > 0 &&
      isValidPosition(
        state.board(),
        state.activePiece(),
        state.rotation(),
        currentX + step,
        state.pieceY()
      )
    ) {
      currentX += step;
      remaining--;
    }

    if (!hardDrop) {
      GameState shifted = new GameState(
        state.board(),
        state.activePiece(),
        state.rotation(),
        currentX,
        state.pieceY(),
        state.score(),
        state.linesCleared(),
        state.turn() + 1,
        false
      );
      return applyGravityStep(shifted);
    }

    int dropY = state.pieceY();
    int rowsDropped = 0;
    while (
      isValidPosition(
        state.board(),
        state.activePiece(),
        state.rotation(),
        currentX,
        dropY + 1
      )
    ) {
      dropY++;
      rowsDropped++;
    }

    return lockAndSpawnNext(
      state.board(),
      state.activePiece(),
      state.rotation(),
      currentX,
      dropY,
      state.score() + rowsDropped * 2,
      state.linesCleared(),
      state.turn() + 1
    );
  }

  /**
   * Advances the active piece downward by a single row (one gravity tick),
   * locking the piece and spawning the next tetromino if downward movement is blocked.
   *
   * @param state current game state
   * @return updated {@link GameState}
   */
  public GameState tickGravity(GameState state) {
    if (state.gameOver()) {
      return state;
    }

    GameState nextTurn = new GameState(
      state.board(),
      state.activePiece(),
      state.rotation(),
      state.pieceX(),
      state.pieceY(),
      state.score(),
      state.linesCleared(),
      state.turn() + 1,
      false
    );

    return applyGravityStep(nextTurn);
  }

  /**
   * Renders the board with the active piece overlaid as an ASCII grid string.
   * Locked blocks are rendered as {@code #}, the active falling piece as {@code @},
   * and empty cells as {@code .}.
   *
   * @param state current game state
   * @return multi-line ASCII representation of the 20x10 board
   */
  public String renderBoard(GameState state) {
    char[][] canvas = new char[GameState.ROWS][GameState.COLS];
    for (int r = 0; r < GameState.ROWS; r++) {
      for (int c = 0; c < GameState.COLS; c++) {
        canvas[r][c] = state.board()[r][c] != 0 ? '#' : '.';
      }
    }

    if (!state.gameOver()) {
      int[][] matrix = state.activePiece().matrix(state.rotation());
      for (int r = 0; r < matrix.length; r++) {
        for (int c = 0; c < matrix[r].length; c++) {
          if (matrix[r][c] != 0) {
            int boardR = state.pieceY() + r;
            int boardC = state.pieceX() + c;
            if (
              boardR >= 0 &&
              boardR < GameState.ROWS &&
              boardC >= 0 &&
              boardC < GameState.COLS
            ) {
              canvas[boardR][boardC] = '@';
            }
          }
        }
      }
    }

    StringBuilder sb = new StringBuilder();
    sb.append("  0123456789\n");
    for (int r = 0; r < GameState.ROWS; r++) {
      sb.append(String.format("%2d", r));
      sb.append(canvas[r]);
      sb.append('\n');
    }
    return sb.toString();
  }

  /**
   * Advances the active piece downward by one row, locking it and spawning the next piece
   * if downward movement is blocked.
   *
   * @param state intermediate state after rotation or horizontal shift
   * @return next {@link GameState}
   */
  private GameState applyGravityStep(GameState state) {
    if (
      isValidPosition(
        state.board(),
        state.activePiece(),
        state.rotation(),
        state.pieceX(),
        state.pieceY() + 1
      )
    ) {
      return new GameState(
        state.board(),
        state.activePiece(),
        state.rotation(),
        state.pieceX(),
        state.pieceY() + 1,
        state.score(),
        state.linesCleared(),
        state.turn(),
        false
      );
    }

    return lockAndSpawnNext(
      state.board(),
      state.activePiece(),
      state.rotation(),
      state.pieceX(),
      state.pieceY(),
      state.score(),
      state.linesCleared(),
      state.turn()
    );
  }

  /**
   * Merges the landed piece into the board, clears full lines, updates the score,
   * and spawns a new tetromino at the top of the well.
   *
   * @param board        current locked grid
   * @param piece        landed tetromino
   * @param rotation     rotation of landed piece
   * @param pieceX       column of landed piece
   * @param pieceY       row of landed piece
   * @param baseScore    score prior to line clears
   * @param linesCleared total lines cleared prior to this lock
   * @param turn         updated turn counter
   * @return new {@link GameState} with the next piece or {@code gameOver = true}
   */
  private GameState lockAndSpawnNext(
    int[][] board,
    Tetromino piece,
    int rotation,
    int pieceX,
    int pieceY,
    int baseScore,
    int linesCleared,
    int turn
  ) {
    int[][] nextBoard = new int[GameState.ROWS][GameState.COLS];
    for (int r = 0; r < GameState.ROWS; r++) {
      System.arraycopy(board[r], 0, nextBoard[r], 0, GameState.COLS);
    }

    int[][] matrix = piece.matrix(rotation);
    for (int r = 0; r < matrix.length; r++) {
      for (int c = 0; c < matrix[r].length; c++) {
        if (matrix[r][c] != 0) {
          int br = pieceY + r;
          int bc = pieceX + c;
          if (
            br >= 0 && br < GameState.ROWS && bc >= 0 && bc < GameState.COLS
          ) {
            nextBoard[br][bc] = 1;
          }
        }
      }
    }

    int clearedThisTurn = 0;
    int writeRow = GameState.ROWS - 1;
    int[][] compacted = new int[GameState.ROWS][GameState.COLS];
    for (int readRow = GameState.ROWS - 1; readRow >= 0; readRow--) {
      boolean full = true;
      for (int c = 0; c < GameState.COLS; c++) {
        if (nextBoard[readRow][c] == 0) {
          full = false;
          break;
        }
      }
      if (full) {
        clearedThisTurn++;
      } else {
        compacted[writeRow--] = nextBoard[readRow];
      }
    }

    int linePoints = switch (clearedThisTurn) {
      case 1 -> 100;
      case 2 -> 300;
      case 3 -> 500;
      case 4 -> 800;
      default -> 0;
    };

    Tetromino nextPiece = Tetromino.random();
    int spawnX = (GameState.COLS - nextPiece.matrix(0)[0].length) / 2;
    boolean gameOver = !isValidPosition(compacted, nextPiece, 0, spawnX, 0);
    return new GameState(
      compacted,
      nextPiece,
      0,
      spawnX,
      0,
      baseScore + linePoints,
      linesCleared + clearedThisTurn,
      turn,
      gameOver
    );
  }

  /**
   * Checks whether a tetromino at the given rotation and coordinates fits within the board
   * without overlapping locked cells.
   *
   * @param board    20x10 grid
   * @param piece    tetromino type
   * @param rotation rotation index
   * @param targetX  candidate X coordinate
   * @param targetY  candidate Y coordinate
   * @return {@code true} if all occupied piece cells are in-bounds and unoccupied
   */
  private boolean isValidPosition(
    int[][] board,
    Tetromino piece,
    int rotation,
    int targetX,
    int targetY
  ) {
    int[][] matrix = piece.matrix(rotation);
    for (int r = 0; r < matrix.length; r++) {
      for (int c = 0; c < matrix[r].length; c++) {
        if (matrix[r][c] == 0) {
          continue;
        }
        int br = targetY + r;
        int bc = targetX + c;
        if (bc < 0 || bc >= GameState.COLS || br < 0 || br >= GameState.ROWS) {
          return false;
        }
        if (board[br][bc] != 0) {
          return false;
        }
      }
    }
    return true;
  }
}
