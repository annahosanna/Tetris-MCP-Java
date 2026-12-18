package com.example.mcp.tetris;

import java.util.Arrays;

/**
 * Immutable snapshot of a turn-based Tetris game serialized inside the client state token.
 *
 * @param board        20x10 integer grid where {@code 0} is empty and {@code 1} is a locked block
 * @param activePiece  currently falling tetromino type
 * @param rotation     current rotation index ({@code 0..3})
 * @param pieceX       column offset of the active piece's top-left bounding box
 * @param pieceY       row offset of the active piece's top-left bounding box
 * @param score        accumulated player score
 * @param linesCleared total rows cleared so far
 * @param turn         monotonically increasing turn counter
 * @param gameOver     {@code true} when a newly spawned piece collides immediately
 */
public record GameState(
  int[][] board,
  Tetromino activePiece,
  int rotation,
  int pieceX,
  int pieceY,
  int score,
  int linesCleared,
  int turn,
  boolean gameOver
) {
  /** Standard Tetris well height in rows. */
  public static final int ROWS = 20;

  /** Standard Tetris well width in columns. */
  public static final int COLS = 10;

  /**
   * Creates a deep copy of the board array to preserve immutability across turns.
   *
   * @return a cloned 2D integer grid
   */
  public int[][] copyBoard() {
    int[][] copy = new int[ROWS][COLS];
    for (int r = 0; r < ROWS; r++) {
      copy[r] = Arrays.copyOf(board[r], COLS);
    }
    return copy;
  }
}
