package com.example.mcp.tetris;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Represents the seven standard Tetris pieces and their four clockwise rotation matrices.
 */
public enum Tetromino {
    I(new int[][][]{
        {{0, 0, 0, 0}, {1, 1, 1, 1}, {0, 0, 0, 0}, {0, 0, 0, 0}},
        {{0, 0, 1, 0}, {0, 0, 1, 0}, {0, 0, 1, 0}, {0, 0, 1, 0}},
        {{0, 0, 0, 0}, {0, 0, 0, 0}, {1, 1, 1, 1}, {0, 0, 0, 0}},
        {{0, 1, 0, 0}, {0, 1, 0, 0}, {0, 1, 0, 0}, {0, 1, 0, 0}}
    }),
    O(new int[][][]{
        {{1, 1}, {1, 1}},
        {{1, 1}, {1, 1}},
        {{1, 1}, {1, 1}},
        {{1, 1}, {1, 1}}
    }),
    T(new int[][][]{
        {{0, 1, 0}, {1, 1, 1}, {0, 0, 0}},
        {{0, 1, 0}, {0, 1, 1}, {0, 1, 0}},
        {{0, 0, 0}, {1, 1, 1}, {0, 1, 0}},
        {{0, 1, 0}, {1, 1, 0}, {0, 1, 0}}
    }),
    S(new int[][][]{
        {{0, 1, 1}, {1, 1, 0}, {0, 0, 0}},
        {{0, 1, 0}, {0, 1, 1}, {0, 0, 1}},
        {{0, 0, 0}, {0, 1, 1}, {1, 1, 0}},
        {{1, 0, 0}, {1, 1, 0}, {0, 1, 0}}
    }),
    Z(new int[][][]{
        {{1, 1, 0}, {0, 1, 1}, {0, 0, 0}},
        {{0, 0, 1}, {0, 1, 1}, {0, 1, 0}},
        {{0, 0, 0}, {1, 1, 0}, {0, 1, 1}},
        {{0, 1, 0}, {1, 1, 0}, {1, 0, 0}}
    }),
    J(new int[][][]{
        {{1, 0, 0}, {1, 1, 1}, {0, 0, 0}},
        {{0, 1, 1}, {0, 1, 0}, {0, 1, 0}},
        {{0, 0, 0}, {1, 1, 1}, {0, 0, 1}},
        {{0, 1, 0}, {0, 1, 0}, {1, 1, 0}}
    }),
    L(new int[][][]{
        {{0, 0, 1}, {1, 1, 1}, {0, 0, 0}},
        {{0, 1, 0}, {0, 1, 0}, {0, 1, 1}},
        {{0, 0, 0}, {1, 1, 1}, {1, 0, 0}},
        {{1, 1, 0}, {0, 1, 0}, {0, 1, 0}}
    });

    private final int[][][] rotations;

    /**
     * Constructs a tetromino definition with its four rotation matrices.
     *
     * @param rotations a 3D array indexed by {@code [rotation][row][col]}
     */
    Tetromino(int[][][] rotations) {
        this.rotations = rotations;
    }

    /**
     * Returns the 2D shape matrix for the requested rotation state.
     *
     * @param rotation rotation index (normalized modulo 4)
     * @return the 2D block mask where non-zero indicates a filled cell
     */
    public int[][] matrix(int rotation) {
        int idx = Math.floorMod(rotation, 4);
        return rotations[idx];
    }

    /**
     * Selects a uniformly random tetromino.
     *
     * @return a random {@link Tetromino}
     */
    public static Tetromino random() {
        Tetromino[] values = values();
        return values[ThreadLocalRandom.current().nextInt(values.length)];
    }
}

