package spellscast;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class RoomTest {
  private final AtomicLong clock = new AtomicLong();
  private final Room room =
      new Room(
          clock::get,
          new Random(1) {
            @Override
            public int nextInt(int bound) {
              return 0;
            } // Expel target
          });

  private void holdV(String pid) {
    for (Runes.Point p : stroke(.22, 0, .5, 1, .78, 0)) room.input(pid, p.x(), p.y(), true);
  }

  static List<Runes.Point> stroke(double... xy) {
    var result = new ArrayList<Runes.Point>();
    for (int n = 2; n < xy.length; n += 2) {
      for (int j = 0; j <= 10; j++) {
        double t = j / 10.0;
        result.add(
            new Runes.Point(xy[n - 2] * (1 - t) + xy[n] * t, xy[n - 1] * (1 - t) + xy[n + 1] * t));
      }
    }
    return result;
  }

  @Test
  void recognizesBook() {
    assertEquals("expel", Runes.recognize(stroke(.22, 0, .5, 1, .78, 0)));
    assertEquals("levitate", Runes.recognize(stroke(0, .92, .78, .92, .8, 0)));
    assertEquals("shatter", Runes.recognize(stroke(0, 0, 1, .14, 0, .86, 1, 1)));
    var ring = new ArrayList<Runes.Point>();
    for (int i = 0; i <= 40; i++)
      ring.add(
          new Runes.Point(
              .5 + .4 * Math.cos(i * Math.PI / 20), .5 + .4 * Math.sin(i * Math.PI / 20)));
    assertEquals("banish", Runes.recognize(ring));
    assertEquals("", Runes.recognize(stroke(.1, .1, .11, .12)));
  }

  @Test
  void parallelAdmission() throws Exception {
    try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
      var gate = new CountDownLatch(1);
      List<Future<Integer>> admissions = new ArrayList<>();
      for (int i = 0; i < 12; i++)
        admissions.add(
            workers.submit(
                () -> {
                  gate.await();
                  try {
                    return room.join().slot();
                  } catch (IllegalStateException full) {
                    return -1;
                  }
                }));
      gate.countDown();
      var slots = new ArrayList<Integer>();
      for (var admission : admissions) if (admission.get() >= 0) slots.add(admission.get());
      Collections.sort(slots);
      assertEquals(IntStream.range(0, 10).boxed().toList(), slots);
    }
  }

  @Test
  void contestedTargetDeadlineDisconnectAndRematch() throws Exception {
    var players = IntStream.range(0, 10).mapToObj(i -> room.join().pid()).toList();
    String b = players.getLast();
    room.configure("duel", 60);
    try (var workers = Executors.newFixedThreadPool(players.size())) {
      for (int i = 0; i < 30; i++) {
        room.start();
        clock.addAndGet(3200);
        assertEquals("expel", room.frame().targets().getFirst().spell());
        players.forEach(this::holdV);
        var gate = new CyclicBarrier(players.size());
        var jobs = new ArrayList<Future<Void>>();
        for (String pid : players)
          jobs.add(
              workers.submit(
                  () -> {
                    gate.await();
                    room.input(pid, .78, 0, false);
                    return null;
                  }));
        for (var job : jobs) job.get();
        var after = room.frame();
        assertEquals(1, after.hud().score());
        assertEquals(1, after.hud().wizards().stream().filter(w -> w.score() == 1).count());
        assertEquals(9, after.hud().wizards().stream().filter(w -> w.score() == 0).count());
        assertTrue(after.targets().isEmpty());
        clock.addAndGet(59000);
        holdV(b);
        clock.addAndGet(1000);
        room.input(b, .78, 0, false);
        assertEquals("over", room.frame().hud().status());
        assertEquals(1, room.frame().hud().score());
      }
    }
    room.start();
    for (String pid : players.subList(0, 8)) room.leave(pid);
    assertEquals("countdown", room.frame().hud().status());
    room.leave(players.get(8));
    assertEquals("lobby", room.frame().hud().status());
    assertEquals(0, room.join().slot());
    room.start();
    clock.addAndGet(63200);
    assertEquals("Draw!", room.frame().hud().result());
  }

  @Test
  void joinDuringPlayReusesOnlyFreeSlotAndPreservesTimerAndScores() {
    var first = room.join();
    room.start();
    assertEquals("lobby", room.frame().hud().status());
    var second = room.join();
    room.start();
    clock.addAndGet(3200);
    var late = room.join();
    holdV(late.pid());
    room.input(late.pid(), .78, 0, false);
    clock.addAndGet(5000);
    room.leave(second.pid());
    var replacement = room.join();
    assertEquals(second.slot(), replacement.slot());
    assertNotEquals(second.pid(), replacement.pid());
    assertEquals(0, replacement.score());
    var hud = room.frame().hud();
    assertEquals(85, hud.timeLeft());
    assertEquals(1, hud.score());
    assertEquals("playing", hud.status());
    room.leave(first.pid());
    clock.addAndGet(85000);
    assertEquals("Wizard 3 wins!", room.frame().hud().result());
    room.leave(late.pid());
    room.join();
    assertEquals(late.pid(), room.frame().hud().finalStandings().getFirst().pid());
  }

  @Test
  void multipleLeadersTieAheadOfOtherPlayers() {
    var players = IntStream.range(0, 10).mapToObj(i -> room.join().pid()).toList();
    room.start();
    clock.addAndGet(3200);
    for (String pid : players.subList(8, 10)) {
      holdV(pid);
      room.input(pid, .78, 0, false);
      clock.addAndGet(2700);
    }
    clock.addAndGet(90000);
    var hud = room.frame().hud();
    assertEquals("2 wizards tie for first!", hud.result());
    assertEquals(
        List.of(8, 9), hud.finalStandings().subList(0, 2).stream().map(Room.Wizard::slot).toList());
  }
}
