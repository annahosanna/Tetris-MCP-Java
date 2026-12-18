package com.example.mcp.tetris;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/**
 * Serializes {@link GameState} instances into Gzip-compressed, URL-safe Base64 tokens
 * signed with HMAC-SHA256 to prevent client-side state tampering.
 */
public final class StateTokenCodec {

  private static final String HMAC_ALGORITHM = "HmacSHA256";
  private final SecretKey secretKey;

  /**
   * Creates a codec using the provided HMAC-SHA256 secret key.
   *
   * @param secretBytes raw key bytes (at least 32 bytes recommended)
   */
  public StateTokenCodec(byte[] secretBytes) {
    if (secretBytes == null || secretBytes.length < 16) {
      throw new IllegalArgumentException(
        "Secret key must be at least 16 bytes."
      );
    }
    this.secretKey = new SecretKeySpec(secretBytes, HMAC_ALGORITHM);
  }

  /**
   * Creates a codec using a freshly generated 256-bit random secret key, or reads
   * {@code TETRIS_HMAC_SECRET} from the environment when configured.
   *
   * @return a configured {@link StateTokenCodec}
   */
  public static StateTokenCodec fromEnvOrRandom() {
    String envSecret = System.getenv("TETRIS_HMAC_SECRET");
    if (envSecret != null && !envSecret.isBlank()) {
      return new StateTokenCodec(envSecret.getBytes(StandardCharsets.UTF_8));
    }
    byte[] randomKey = new byte[32];
    new SecureRandom().nextBytes(randomKey);
    return new StateTokenCodec(randomKey);
  }

  /**
   * Serializes, Gzip-compresses, Base64-encodes, and signs a {@link GameState}.
   *
   * @param state the game state to encode
   * @return a signed token formatted as {@code <base64Payload>.<base64HmacSha256>}
   */
  public String encode(GameState state) {
    try {
      byte[] jsonBytes = toJson(state)
        .encode()
        .getBytes(StandardCharsets.UTF_8);
      byte[] gzipped = gzip(jsonBytes);
      String payload = Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(gzipped);
      byte[] signature = computeHmac(payload.getBytes(StandardCharsets.UTF_8));
      String encodedSig = Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(signature);
      return payload + "." + encodedSig;
    } catch (IOException | GeneralSecurityException e) {
      throw new IllegalStateException("Failed to encode state token", e);
    }
  }

  /**
   * Verifies the HMAC-SHA256 signature and decodes a client-supplied state token.
   *
   * @param token the signed token string
   * @return the verified {@link GameState}
   * @throws IllegalArgumentException if the token is malformed or its signature is invalid
   */
  public GameState decode(String token) {
    if (token == null || token.isBlank()) {
      throw new IllegalArgumentException("State token is missing.");
    }
    int dotIndex = token.indexOf('.');
    if (dotIndex <= 0 || dotIndex == token.length() - 1) {
      throw new IllegalArgumentException("Malformed state token format.");
    }

    String payload = token.substring(0, dotIndex);
    String providedSigStr = token.substring(dotIndex + 1);

    try {
      byte[] providedSig = Base64.getUrlDecoder().decode(providedSigStr);
      byte[] expectedSig = computeHmac(
        payload.getBytes(StandardCharsets.UTF_8)
      );
      if (!MessageDigest.isEqual(expectedSig, providedSig)) {
        throw new IllegalArgumentException(
          "Invalid state token signature: tampering detected."
        );
      }

      byte[] gzipped = Base64.getUrlDecoder().decode(payload);
      byte[] jsonBytes = gunzip(gzipped);
      JsonObject json = new JsonObject(
        new String(jsonBytes, StandardCharsets.UTF_8)
      );
      return fromJson(json);
    } catch (IllegalArgumentException e) {
      throw e;
    } catch (Exception e) {
      throw new IllegalArgumentException("Corrupted state token payload.", e);
    }
  }

  /**
   * Computes an HMAC-SHA256 digest over the given payload bytes.
   *
   * @param data input bytes to authenticate
   * @return raw 32-byte MAC digest
   * @throws GeneralSecurityException if HmacSHA256 is unavailable
   */
  private byte[] computeHmac(byte[] data) throws GeneralSecurityException {
    Mac mac = Mac.getInstance(HMAC_ALGORITHM);
    mac.init(secretKey);
    return mac.doFinal(data);
  }

  /**
   * Compresses raw bytes using GZIP.
   *
   * @param raw uncompressed data
   * @return GZIP-compressed byte array
   * @throws IOException if stream compression fails
   */
  private static byte[] gzip(byte[] raw) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (GZIPOutputStream gzip = new GZIPOutputStream(out)) {
      gzip.write(raw);
    }
    return out.toByteArray();
  }

  /**
   * Decompresses GZIP-compressed bytes with a strict size cap to prevent zip bombs.
   *
   * @param compressed GZIP data
   * @return uncompressed byte array
   * @throws IOException if decompression fails or exceeds 64 KB
   */
  private static byte[] gunzip(byte[] compressed) throws IOException {
    try (
      GZIPInputStream gzip = new GZIPInputStream(
        new ByteArrayInputStream(compressed)
      );
      ByteArrayOutputStream out = new ByteArrayOutputStream()
    ) {
      byte[] buffer = new byte[1024];
      int total = 0;
      int read;
      while ((read = gzip.read(buffer)) != -1) {
        total += read;
        if (total > 65_536) {
          throw new IOException(
            "Decompressed state exceeds maximum allowed size."
          );
        }
        out.write(buffer, 0, read);
      }
      return out.toByteArray();
    }
  }

  /**
   * Converts a {@link GameState} record into an explicit {@link JsonObject} without reflection.
   *
   * @param state game state instance
   * @return serialized JSON representation
   */
  private static JsonObject toJson(GameState state) {
    JsonArray rows = new JsonArray();
    for (int r = 0; r < GameState.ROWS; r++) {
      JsonArray cols = new JsonArray();
      for (int c = 0; c < GameState.COLS; c++) {
        cols.add(state.board()[r][c]);
      }
      rows.add(cols);
    }

    return new JsonObject()
      .put("board", rows)
      .put("activePiece", state.activePiece().name())
      .put("rotation", state.rotation())
      .put("pieceX", state.pieceX())
      .put("pieceY", state.pieceY())
      .put("score", state.score())
      .put("linesCleared", state.linesCleared())
      .put("turn", state.turn())
      .put("gameOver", state.gameOver());
  }

  /**
   * Reconstructs a {@link GameState} record from a validated {@link JsonObject}.
   *
   * @param json parsed JSON object
   * @return reconstructed {@link GameState}
   */
  private static GameState fromJson(JsonObject json) {
    JsonArray rows = json.getJsonArray("board");
    if (rows == null || rows.size() != GameState.ROWS) {
      throw new IllegalArgumentException("Invalid board row count.");
    }

    int[][] board = new int[GameState.ROWS][GameState.COLS];
    for (int r = 0; r < GameState.ROWS; r++) {
      JsonArray cols = rows.getJsonArray(r);
      if (cols == null || cols.size() != GameState.COLS) {
        throw new IllegalArgumentException("Invalid board column count.");
      }
      for (int c = 0; c < GameState.COLS; c++) {
        board[r][c] = cols.getInteger(c);
      }
    }

    return new GameState(
      board,
      Tetromino.valueOf(json.getString("activePiece")),
      json.getInteger("rotation"),
      json.getInteger("pieceX"),
      json.getInteger("pieceY"),
      json.getInteger("score"),
      json.getInteger("linesCleared"),
      json.getInteger("turn"),
      json.getBoolean("gameOver", false)
    );
  }
}
