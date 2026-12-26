import pl.kataklizm.physics.*;

public class PhysicsTest {
    static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        System.out.println("OK " + name);
    }
    static double speed(double[] v) { return Math.hypot(v[0], v[2]); }

    public static void main(String[] args) {
        var t = new Snapshot(Kind.TORNADO, 1, 3, 0, 64, 0, 0.1, 0, 12, 70, 1, 0, 1);
        check(speed(t.wind(12, 65, 0, 0)) > speed(t.wind(2, 65, 0, 0)), "tornado: rdzeń słabszy niż ściana");
        check(speed(t.wind(12, 65, 0, 0)) > speed(t.wind(60, 65, 0, 0)), "tornado: zanik z odległością");
        check(t.wind(12, 65, 0, 0)[2] < 0, "tornado: rotacja przeciwna do zegara");
        check(t.wind(8, 65, 0, 0)[1] > 20, "tornado: prąd wstępujący");
        var h = new Snapshot(Kind.HURRICANE, 2, 3, 0, 64, 0, 0, -0.06, 60, 55, 0, -1, 1);
        check(h.holland(2) < 5 && Math.abs(h.holland(60) - 55) < 0.01, "huragan: oko i ściana oka");
        check(speed(h.wind(60, 65, 0, 0)) > speed(h.wind(-60, 65, 0, 0)), "huragan: prawa strona silniejsza");
        check(h.pressure(0, 0) < 960 && h.pressure(2000, 0) > 1010, "huragan: ciśnienie");
        check(Math.abs(Snapshot.windChill(-10, 30 / 3.6) + 20) < 1, "wind chill");
    }
}
