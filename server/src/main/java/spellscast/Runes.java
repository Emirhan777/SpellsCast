package spellscast;

import java.util.ArrayList;
import java.util.List;

/** Server-side counterpart of game/spells.js. Stroke order and aspect ratio matter. */
final class Runes {
  record Point(double x, double y) {
    double distance(Point p) {
      return Math.hypot(x - p.x, y - p.y);
    }
  }

  private record Template(String id, List<Point> points) {}

  private static final int COUNT = 64;
  private static final double LIMIT = Math.toRadians(18);
  private static final double PHI = (Math.sqrt(5) - 1) / 2;
  private static final List<Template> BOOK = templates();

  private static List<Template> templates() {
    var book = new ArrayList<Template>();
    add(book, "expel", .22, 0, .5, 1, .78, 0);
    add(book, "levitate", 0, .92, .78, .92, .8, 0);
    add(book, "shatter", 0, 0, 1, .14, 0, .86, 1, 1);
    for (int direction : new int[] {1, -1}) {
      for (int start = 0; start < 8; start++) {
        var ring = new ArrayList<Point>();
        for (int i = 0; i <= 28; i++) {
          double angle = (Math.round(start * 28.0 / 8) + direction * i) * Math.PI / 14;
          ring.add(new Point(.5 + .5 * Math.sin(angle), .5 - .5 * Math.cos(angle)));
        }
        book.add(new Template("banish", normalize(ring)));
      }
    }
    return List.copyOf(book);
  }

  private static void add(List<Template> book, String id, double... xy) {
    var points = new ArrayList<Point>();
    for (int i = 0; i < xy.length; i += 2) points.add(new Point(xy[i], xy[i + 1]));
    book.add(new Template(id, normalize(points)));
  }

  private static double length(List<Point> p) {
    double sum = 0;
    for (int i = 1; i < p.size(); i++) sum += p.get(i).distance(p.get(i - 1));
    return sum;
  }

  private static List<Point> normalize(List<Point> path) {
    double step = length(path) / (COUNT - 1);
    var points = new ArrayList<Point>();
    int segment = 1;
    double before = 0;
    for (int i = 0; i < COUNT; i++) {
      double at = step * i;
      Point a = path.get(segment - 1), b = path.get(segment);
      double span = a.distance(b);
      while (before + span < at && segment < path.size() - 1) {
        before += span;
        a = b;
        b = path.get(++segment);
        span = a.distance(b);
      }
      double k = span == 0 ? 0 : Math.clamp((at - before) / span, 0, 1);
      points.add(new Point(a.x + k * (b.x - a.x), a.y + k * (b.y - a.y)));
    }
    var xs = points.stream().mapToDouble(Point::x).summaryStatistics();
    var ys = points.stream().mapToDouble(Point::y).summaryStatistics();
    double size = Math.max(xs.getMax() - xs.getMin(), ys.getMax() - ys.getMin());
    double cx = (xs.getMax() + xs.getMin()) / 2, cy = (ys.getMax() + ys.getMin()) / 2;
    if (size == 0) return List.of();
    return points.stream().map(p -> new Point((p.x - cx) / size, (p.y - cy) / size)).toList();
  }

  private static double distance(List<Point> drawn, List<Point> template, double angle) {
    double cos = Math.cos(angle), sin = Math.sin(angle), sum = 0;
    for (int i = 0; i < COUNT; i++) {
      Point p = drawn.get(i), t = template.get(i);
      sum += Math.hypot(p.x * cos - p.y * sin - t.x, p.x * sin + p.y * cos - t.y);
    }
    return sum / COUNT;
  }

  static String recognize(List<Point> path) {
    if (path.size() < 4 || length(path) < .22) return "";
    var drawn = normalize(path);
    if (drawn.isEmpty()) return "";
    boolean closed = drawn.getFirst().distance(drawn.getLast()) <= .38;
    double best = .24;
    String match = "";
    for (var template : BOOK) {
      if (template.id.equals("banish") && !closed) continue;
      double lo = -LIMIT, hi = LIMIT;
      double a = hi - PHI * (hi - lo), b = lo + PHI * (hi - lo);
      double da = distance(drawn, template.points, a), db = distance(drawn, template.points, b);
      for (int i = 0; i < 14; i++) {
        if (da < db) {
          hi = b;
          b = a;
          db = da;
          a = hi - PHI * (hi - lo);
          da = distance(drawn, template.points, a);
        } else {
          lo = a;
          a = b;
          da = db;
          b = lo + PHI * (hi - lo);
          db = distance(drawn, template.points, b);
        }
      }
      double d = Math.min(da, db);
      if (d <= best) {
        best = d;
        match = template.id;
      }
    }
    return match;
  }
}
