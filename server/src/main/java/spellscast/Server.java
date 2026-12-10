package spellscast;

import com.google.gson.*;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import io.javalin.Javalin;
import io.javalin.http.*;
import io.javalin.websocket.WsContext;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.random.RandomGenerator;

/**
 * Jetty dispatches connections on worker threads. Independent scheduled room tasks advance
 * deadlines and broadcast immutable snapshots even when a screen is asleep.
 */
public final class Server {
  private static final Gson JSON = new GsonBuilder().serializeNulls().create();
  private static final SecureRandom RANDOM = new SecureRandom();
  private static final long EMPTY_TTL = 600_000;

  private static long now() {
    return TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
  }

  private static final class Peer {
    final WsContext socket;
    final String pid; // null for the display
    Future<Void> pending;
    String lastHud;

    Peer(WsContext socket, String pid) {
      this.socket = socket;
      this.pid = pid;
    }

    void publish(String frame, String hud) throws Exception {
      if (pending != null && !pending.isDone()) return; // latest snapshot on next tick
      if (pending != null) pending.get();
      if (pid != null && hud.equals(lastHud)) return;
      var write = new CompletableFuture<Void>();
      pending = write;
      socket
          .session
          .getRemote()
          .sendString(
              pid == null ? frame : hud,
              new org.eclipse.jetty.websocket.api.WriteCallback() {
                public void writeSuccess() {
                  write.complete(null);
                }

                public void writeFailed(Throwable error) {
                  write.completeExceptionally(error);
                }
              });
      lastHud = hud;
    }
  }

  private static final class Match {
    final Room room = new Room(Server::now, RandomGenerator.getDefault());
    final String code, key = UUID.randomUUID().toString().replace("-", "");
    final String resumeKey = UUID.randomUUID().toString();
    final Map<String, Peer> peers = new LinkedHashMap<>();
    boolean opened;
    long emptySince = now();
    ScheduledFuture<?> ticker;

    Match(String code) {
      this.code = code;
    }
  }

  private final ConcurrentMap<String, Match> matches = new ConcurrentHashMap<>();
  private final ScheduledThreadPoolExecutor clocks =
      new ScheduledThreadPoolExecutor(
          Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors())));

  Server() {
    clocks.setRemoveOnCancelPolicy(true);
  }

  private Match create() {
    while (true) {
      String code = Integer.toString(100000 + RANDOM.nextInt(900000));
      Match m = new Match(code);
      if (matches.putIfAbsent(code, m) == null) {
        m.ticker = clocks.scheduleWithFixedDelay(() -> tick(m), 0, 33, TimeUnit.MILLISECONDS);
        return m;
      }
    }
  }

  private void remove(Match m) {
    matches.remove(m.code, m);
    m.ticker.cancel(false);
  }

  private void tick(Match m) {
    List<Peer> peers;
    Room.Frame frame;
    synchronized (m) {
      if (m.peers.isEmpty() && now() - m.emptySince >= EMPTY_TTL) {
        remove(m);
        return;
      }
      if (m.peers.isEmpty()) return;
      frame = m.room.frame();
      peers = List.copyOf(m.peers.values());
    }
    String board = JSON.toJson(Map.of("type", "frame", "frame", frame));
    String hud = JSON.toJson(Map.of("type", "hud", "hud", frame.hud()));
    for (var p : peers) {
      try {
        p.publish(board, hud);
      } catch (Exception e) {
        p.socket.closeSession(1011, "Connection lost");
      }
    }
  }

  private Match require(String code) {
    Match m = matches.get(code);
    if (m == null) throw new NotFoundResponse("Room expired. Scan the current screen.");
    return m;
  }

  private void open(WsContext ctx) {
    Match m = matches.get(ctx.pathParam("code"));
    if (m == null) {
      ctx.closeSession(1008, "Room expired. Scan the screen again.");
      return;
    }
    boolean display = ctx.pathParam("role").equals("display");
    synchronized (m) {
      if (matches.get(m.code) != m) {
        ctx.closeSession(1008, "Room expired");
        return;
      }
      String pid = null;
      int slot = -1;
      if (display) {
        String credential = m.opened ? m.resumeKey : m.key;
        if (!credential.equals(ctx.queryParam("key"))
            || m.peers.values().stream().anyMatch(p -> p.pid == null)) {
          ctx.closeSession(1008, "Invalid or occupied display");
          return;
        }
        m.opened = true;
      } else {
        if (!"player".equals(ctx.pathParam("role")) || !m.opened) {
          ctx.closeSession(1008, "Open the big screen first");
          return;
        }
        try {
          var wizard = m.room.join();
          pid = wizard.pid();
          slot = wizard.slot();
        } catch (IllegalStateException full) {
          ctx.closeSession(1008, full.getMessage());
          return;
        }
      }
      ctx.attribute("match", m);
      ctx.attribute("peer", new Peer(ctx, pid));
      m.peers.put(ctx.sessionId(), ctx.attribute("peer"));
      var welcome = new JsonObject();
      welcome.addProperty("type", "welcome");
      welcome.addProperty("pid", display ? "display" : pid);
      welcome.addProperty("slot", slot);
      if (display) welcome.addProperty("resumeKey", m.resumeKey);
      ctx.send(welcome.toString());
    }
    ctx.enableAutomaticPings(15, TimeUnit.SECONDS);
  }

  private void close(WsContext ctx) {
    Match m = ctx.attribute("match");
    if (m == null) return;
    synchronized (m) {
      Peer p = m.peers.remove(ctx.sessionId());
      if (p != null && p.pid != null) m.room.leave(p.pid);
      if (m.peers.isEmpty()) m.emptySince = now();
    }
  }

  private void message(WsContext ctx, String text) {
    Match m = ctx.attribute("match");
    Peer p = ctx.attribute("peer");
    if (m == null || p == null) return;
    try {
      JsonObject data = JsonParser.parseString(text).getAsJsonObject();
      switch (data.get("type").getAsString()) {
        case "input" -> {
          if (p.pid != null)
            m.room.input(
                p.pid,
                data.get("x").getAsDouble(),
                data.get("y").getAsDouble(),
                data.get("c").getAsInt() == 1);
        }
        case "start", "again" -> m.room.start();
        case "configure" -> {
          if (p.pid == null)
            m.room.configure(data.get("mode").getAsString(), data.get("duration").getAsInt());
        }
        case "invite" -> {
          synchronized (m.room) {
            var hud = m.room.frame().hud();
            if (!hud.mode().equals("duel")) m.room.configure("duel", hud.duration());
          }
        }
        case "center" -> {
          /* calibration is local to the controller */
        }
        default -> ctx.closeSession(1008, "Unknown game message");
      }
    } catch (RuntimeException malformed) {
      ctx.closeSession(1007, "Invalid game message");
    }
  }

  Javalin app() {
    var app =
        Javalin.create(
            config -> {
              config.staticFiles.add("/public");
              config.jetty.modifyWebSocketServletFactory(
                  f -> {
                    f.setMaxTextMessageSize(2048);
                    f.setIdleTimeout(Duration.ofSeconds(65));
                  });
              config.events.serverStopped(clocks::shutdownNow);
            });
    app.post(
        "/api/rooms",
        ctx -> {
          Match m = create();
          ctx.status(201)
              .contentType("application/json")
              .result(JSON.toJson(Map.of("code", m.code, "key", m.key)));
        });
    app.get(
        "/api/rooms/{code}/screen",
        ctx -> {
          Match m = require(ctx.pathParam("code"));
          if (!m.key.equals(ctx.header("Authorization"))) throw new ForbiddenResponse();
          synchronized (m) {
            ctx.contentType("application/json").result(JSON.toJson(Map.of("opened", m.opened)));
          }
        });
    app.delete(
        "/api/rooms/{code}/screen",
        ctx -> {
          Match m = require(ctx.pathParam("code"));
          if (!m.key.equals(ctx.header("Authorization"))) throw new ForbiddenResponse();
          synchronized (m) {
            if (!m.opened) remove(m);
          }
          ctx.status(204);
        });
    app.get(
        "/api/qr",
        ctx -> {
          String url = ctx.queryParam("url");
          if (url == null || url.length() > 1024) throw new BadRequestResponse();
          var matrix = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 200, 200);
          var svg =
              new StringBuilder(
                  "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 200 200'><rect width='200'"
                      + " height='200' fill='white'/><path d='");
          for (int y = 0; y < 200; y++)
            for (int x = 0; x < 200; x++)
              if (matrix.get(x, y))
                svg.append("M").append(x).append(" ").append(y).append("h1v1h-1z");
          ctx.contentType("image/svg+xml").result(svg.append("'/></svg>").toString());
        });
    app.ws(
        "/ws/{code}/{role}",
        ws -> {
          ws.onConnect(this::open);
          ws.onMessage(ctx -> message(ctx, ctx.message()));
          ws.onClose(this::close);
          ws.onError(this::close);
        });
    return app;
  }

  public static void main(String[] args) {
    new Server().app().start(Integer.parseInt(System.getenv().getOrDefault("PORT", "3000")));
  }
}
