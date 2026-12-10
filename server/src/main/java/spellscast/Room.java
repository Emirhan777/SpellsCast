package spellscast;

import java.util.*;
import java.util.function.LongSupplier;
import java.util.random.RandomGenerator;

/**
 * One monitor per room. Socket workers and the room clock use the same lock. No network I/O inside
 * the scoring or admission critical sections.
 */
final class Room {
  record Wizard(String pid, int slot, int score, long lastCast, String spell, Boolean castOk) {}

  record Wand(String pid, int slot, double x, double y, boolean cast) {}

  record Target(long id, String spell, double x, double y) {}

  record Hud(
      String mode,
      String status,
      int duration,
      int timeLeft,
      int lives,
      int score,
      int best,
      int combo,
      List<Wizard> wizards,
      int playerCount,
      int capacity,
      boolean matchReady,
      List<Wizard> finalStandings,
      String result,
      String matchNotice,
      String castPid,
      String spell,
      Boolean castOk,
      long castNumber) {}

  record Frame(Hud hud, List<Target> targets, List<Wand> wands, int countdown) {}

  record Flying(long id, int kind, long birth, double x, double drift) {
    Target at(long now) {
      double sec = (now - birth) / 1000.0;
      double g = .55 * GRAVITY[kind];
      return new Target(
          id, SPELLS[kind], x + drift * sec, 1.08 - Math.sqrt(1.75 * g) * sec + .5 * g * sec * sec);
    }
  }

  private static final String[] SPELLS = {"expel", "levitate", "banish", "shatter"};
  private static final int[] POINTS = {10, 15, 20, 25};
  private static final double[] GRAVITY = {1, .42, .72, 1};
  private static final int STROKE_LIMIT = 600;
  static final int CAPACITY = 10;

  private static final class Player {
    final String pid = UUID.randomUUID().toString();
    final int slot;
    final ArrayDeque<Runes.Point> stroke = new ArrayDeque<>();
    int score;
    long lastCast;
    String spell = "";
    Boolean castOk;

    Wizard snapshot() {
      return new Wizard(pid, slot, score, lastCast, spell, castOk);
    }

    double x = .5, y = .5;
    boolean held;

    Player(int slot) {
      this.slot = slot;
    }
  }

  private final Map<String, Player> players = new LinkedHashMap<>();
  private List<Wizard> finalStandings = List.of();
  private final List<Flying> targets = new ArrayList<>();
  private final LongSupplier clock;
  private final RandomGenerator random;
  private String mode = "duel", state = "lobby", notice = "", result = "";
  private int duration = 90, score, best, lives = 3, combo;
  private long startsAt, endsAt, nextSpawn, targetId, lastHit, castNumber;
  private String castPid = "", spell = "";
  private Boolean castOk;

  Room(LongSupplier clock, RandomGenerator random) {
    this.clock = clock;
    this.random = random;
  }

  synchronized Wizard join() {
    if (players.size() >= CAPACITY)
      throw new IllegalStateException("Room full. All " + CAPACITY + " wands are connected.");
    advance(clock.getAsLong());
    boolean[] taken = new boolean[CAPACITY];
    for (Player player : players.values()) taken[player.slot] = true;
    int slot = 0;
    while (taken[slot]) slot++;
    Player p = new Player(slot);
    players.put(p.pid, p);
    notice = "";
    return p.snapshot();
  }

  synchronized void leave(String pid) {
    advance(clock.getAsLong());
    if (players.remove(pid) == null) return;
    if (players.isEmpty() || (mode.equals("duel") && active() && players.size() < 2)) {
      reset();
      state = "lobby";
      notice = players.isEmpty() ? "" : "Round ended. A second wizard must join to start again.";
    }
  }

  private boolean active() {
    return state.equals("playing") || state.equals("countdown");
  }

  synchronized void configure(String mode, int seconds) {
    if (active()
        || !Set.of("duel", "solo").contains(mode)
        || !Set.of(60, 90, 120, 180).contains(seconds)) return;
    this.mode = mode;
    duration = seconds;
    reset();
    state = "lobby";
  }

  private void reset() {
    targets.clear();
    finalStandings = List.of();
    for (Player p : players.values()) {
      p.score = 0;
      p.spell = "";
      p.castOk = null;
      p.stroke.clear();
      p.held = false;
    }
    lives = 3;
    score = combo = 0;
    spell = castPid = notice = result = "";
    castOk = null;
  }

  synchronized void start() {
    if (active() || !ready()) return;
    reset();
    state = "countdown";
    startsAt = clock.getAsLong() + 3200;
    endsAt = startsAt + duration * 1000L;
    nextSpawn = startsAt;
  }

  private boolean ready() {
    return players.size() >= (mode.equals("duel") ? 2 : 1);
  }

  private void finish() {
    state = "over";
    targets.clear();
    if (mode.equals("solo")) {
      result = "Wand down";
      return;
    }
    finalStandings =
        players.values().stream()
            .map(Player::snapshot)
            .sorted(
                Comparator.comparingInt(Wizard::score).reversed().thenComparingInt(Wizard::slot))
            .toList();
    Wizard first = finalStandings.getFirst();
    long tied = finalStandings.stream().filter(w -> w.score == first.score).count();
    if (tied == 1) result = "Wizard " + (first.slot + 1) + " wins!";
    else if (tied == finalStandings.size()) result = "Draw!";
    else result = tied + " wizards tie for first!";
  }

  private void advance(long now) {
    if (active() && mode.equals("duel") && now >= endsAt) {
      finish();
      return;
    }
    if (state.equals("countdown") && now >= startsAt) state = "playing";
    if (!state.equals("playing")) return;
    for (Iterator<Flying> it = targets.iterator(); it.hasNext(); ) {
      Flying t = it.next();
      if (t.at(now).y > 1.2) {
        it.remove();
        if (mode.equals("solo")) {
          combo = 0;
          if (--lives == 0) {
            finish();
            return;
          }
        }
      }
    }
    if (now >= nextSpawn) {
      targets.add(
          new Flying(
              ++targetId,
              random.nextInt(4),
              now,
              random.nextDouble(.25, .75),
              random.nextDouble(-.04, .04)));
      nextSpawn = now + Math.max(1400, 2700 - score * 2L);
    }
  }

  synchronized void input(String pid, double x, double y, boolean held) {
    Player p = players.get(pid);
    if (p == null || !Double.isFinite(x) || !Double.isFinite(y) || x < 0 || x > 1 || y < 0 || y > 1)
      return;
    long now = clock.getAsLong();
    advance(now);
    p.x = x;
    p.y = y;
    boolean released = p.held && !held;
    if (held || released) {
      if (p.stroke.size() == STROKE_LIMIT) p.stroke.removeFirst();
      p.stroke.addLast(new Runes.Point(x, y));
    }
    p.held = held;
    if (!released) return;
    String rune = Runes.recognize(List.copyOf(p.stroke));
    p.stroke.clear();
    if (!state.equals("playing")) {
      if (mode.equals("solo") && !active() && !rune.isEmpty()) start();
      return;
    }
    // Selection, removal, and score update are indivisible to other workers.
    Flying hit =
        targets.stream()
            .filter(t -> SPELLS[t.kind].equals(rune))
            .min(
                Comparator.comparingDouble(
                    t -> {
                      Target pos = t.at(now);
                      return Math.hypot((pos.x - x) * 16 / 9, pos.y - y);
                    }))
            .orElse(null);
    castNumber++;
    castPid = pid;
    castOk = hit != null;
    spell = rune.isEmpty() ? "Misfire" : Character.toUpperCase(rune.charAt(0)) + rune.substring(1);
    p.spell = spell;
    p.castOk = castOk;
    p.lastCast = castNumber;
    if (hit == null) {
      combo = 0;
      return;
    }
    targets.remove(hit);
    boolean solo = mode.equals("solo");
    combo = solo && now - lastHit < 2600 ? combo + 1 : 1;
    int gain = solo ? POINTS[hit.kind] * Math.min(5, combo) : 1;
    p.score += gain;
    score += gain;
    best = Math.max(best, score);
    lastHit = now;
  }

  synchronized Frame frame() {
    long now = clock.getAsLong();
    advance(now);
    int remaining =
        state.equals("over")
            ? 0
            : state.equals("playing") && mode.equals("duel")
                ? (int) Math.ceil((endsAt - now) / 1000.0)
                : duration;
    var wizards = players.values().stream().map(Player::snapshot).toList();
    var hud =
        new Hud(
            mode,
            state,
            duration,
            remaining,
            lives,
            score,
            best,
            combo,
            wizards,
            wizards.size(),
            CAPACITY,
            ready(),
            finalStandings,
            result,
            notice,
            castPid,
            spell,
            castOk,
            castNumber);
    return new Frame(
        hud,
        targets.stream().map(t -> t.at(now)).toList(),
        players.values().stream().map(p -> new Wand(p.pid, p.slot, p.x, p.y, p.held)).toList(),
        state.equals("countdown") ? (int) Math.ceil((startsAt - now) / 1000.0) : 0);
  }
}
