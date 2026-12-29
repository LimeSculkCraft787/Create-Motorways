package com.sculkcrafterthefirst.motorways;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class MarkingTools {

    public static void msg(Player player, String text) {
        player.displayClientMessage(Component.literal(text), true);
    }

    // Findet die Stelle der Straße, auf die der Spieler zielt (sonst null, mit Meldung)
    public static RoadLocator.Hit pick(Level level, Player player) {
        return pick(level, player, false);
    }

    // quiet = true: keine Meldungen (für die Vorschau)
    public static RoadLocator.Hit pick(Level level, Player player, boolean quiet) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 end = eye.add(look.scale(6.0));
        BlockHitResult hit = level.clip(new ClipContext(eye, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.MISS) {
            if (!quiet) {
                msg(player, "Keine Straße in Reichweite");
            }
            return null;
        }
        RoadLocator.Hit road = RoadLocator.find(level, hit.getLocation());
        if (road == null) {
            if (!quiet) {
                msg(player, "Hier ist keine Straße");
            }
            return null;
        }

        // Treffpunkt auf der Oberfläche der Straße genauer bestimmen
        if (look.y < -0.01) {
            double t = (road.top() - eye.y) / look.y;
            Vec3 q = eye.add(look.scale(t));
            RoadLocator.Hit refined = RoadLocator.find(level, q);
            if (refined != null && refined.road() == road.road()) {
                road = refined;
            }
        }
        return road;
    }

        // Bordsteine: das Stück der angeklickten Seite
    private static boolean removeCurbAt(RoadLocator.Hit road) {
        int side = road.lat() >= 0 ? 1 : -1;
        List<RoadNodeBlockEntity.Curb> curbs = road.road().curbs;
        for (int i = 0; i < curbs.size(); i++) {
            RoadNodeBlockEntity.Curb c = curbs.get(i);
            if (c.side == side && road.s() >= c.s0 && road.s() <= c.s1) {
                curbs.remove(i);
                road.node().markingsChanged();
                return true;
            }
        }
        return false;
    }

    // Fügt einen Bordstein ein und überschreibt dabei überlappende Teile derselben Seite
    public static void addCurb(List<RoadNodeBlockEntity.Curb> list, RoadNodeBlockEntity.Curb n) {
        List<RoadNodeBlockEntity.Curb> result = new ArrayList<>();
        for (RoadNodeBlockEntity.Curb c : list) {
            if (c.side != n.side || c.s1 <= n.s0 || c.s0 >= n.s1) {
                result.add(c);
                continue;
            }
            if (c.s0 < n.s0) {
                result.add(c.sub(c.s0, n.s0));
            }
            if (c.s1 > n.s1) {
                result.add(c.sub(n.s1, c.s1));
            }
        }
        result.add(n);
        list.clear();
        list.addAll(result);
    }

    // Entfernt die Markierung (Pfeil, Linie, Fläche oder Bordstein) an der getroffenen Stelle
    public static boolean removeAt(RoadLocator.Hit road) {
        
        if (removeRoadBumpAt(road)) {
            return true;
        }
        // Klicks am Rand oder neben dem Straßenband treffen zuerst den Bordstein
        if (Math.abs(road.lat()) >= road.road().width / 2.0 - 0.05 && removeCurbAt(road)) {
            return true;
        }
        if (removeArrowAt(road)) {
            return true;
        }
        if (removeLineAt(road)) {
            return true;
        }
        return removeAreaAt(road);
    }

    // Speed Bumps
    private static boolean removeRoadBumpAt(RoadLocator.Hit road) {
        List<RoadNodeBlockEntity.RoadBump> bumps = road.road().bumps;
        double halfLength = Config.ROAD_BUMP_LENGTH.get() / 2.0 + 0.2;
        for (int i = 0; i < bumps.size(); i++) {
            if (Math.abs(road.s() - bumps.get(i).s()) <= halfLength) {
                bumps.remove(i);
                road.node().markingsChanged();
                return true;
            }
        }
        return false;
    }
    public static boolean addRoadBump(List<RoadNodeBlockEntity.RoadBump> bumps, double s) {
        double halfLength = Config.ROAD_BUMP_LENGTH.get() / 2.0;
        for (RoadNodeBlockEntity.RoadBump bump : bumps) {
            if (Math.abs(s - bump.s()) < halfLength) {
                return false;
            }
        }
        bumps.add(new RoadNodeBlockEntity.RoadBump(s));
        return true;
    }

    // Haltelinien und Zebrastreifen: die Fläche, auf die geklickt wurde
    private static boolean removeAreaAt(RoadLocator.Hit road) {
        List<RoadNodeBlockEntity.Area> areas = road.road().areas;
        for (int i = 0; i < areas.size(); i++) {
            RoadNodeBlockEntity.Area a = areas.get(i);
            if (road.s() >= a.s0() - 0.05 && road.s() <= a.s1() + 0.05
                    && road.lat() >= a.l0() - 0.05 && road.lat() <= a.l1() + 0.05) {
                areas.remove(i);
                road.node().markingsChanged();
                return true;
            }
        }
        return false;
    }
    
    private static boolean removeArrowAt(RoadLocator.Hit road) {
        List<RoadNodeBlockEntity.Marking> list = road.road().markings;
        double roadLen = road.road().curve(road.node().getBlockPos()).length;
        int bestIdx = -1;
        double bestScore = Double.MAX_VALUE;
        for (int i = 0; i < list.size(); i++) {
            RoadNodeBlockEntity.Marking m = list.get(i);
            double len = m.type().lengthBlocks();
            double halfLen = len / 2.0 + 0.3;
            double halfWidth = m.type().widthBlocks() / 2.0 + 0.3;
            double center = m.s();
            if (roadLen > len) {
                center = Math.max(len / 2.0, Math.min(roadLen - len / 2.0, center));
            }
            double ds = Math.abs(center - road.s());
            double dl = Math.abs(m.lat() - road.lat());
            if (ds > halfLen || dl > halfWidth) {
                continue;
            }
            double score = ds / halfLen + dl / halfWidth;
            if (score < bestScore) {
                bestScore = score;
                bestIdx = i;
            }
        }
        if (bestIdx < 0) {
            return false;
        }
        list.remove(bestIdx);
        road.node().markingsChanged();
        return true;
    }

    // Linien (Mittel- und Randlinien): die, deren Seitenabstand dem Treffer am nächsten liegt
    private static boolean removeLineAt(RoadLocator.Hit road) {
        List<RoadNodeBlockEntity.Line> lines = road.road().lines;
        int bestIdx = -1;
        double bestD = 0.8;
        for (int i = 0; i < lines.size(); i++) {
            RoadNodeBlockEntity.Line l = lines.get(i);
            if (road.s() < l.s0() - 0.1 || road.s() > l.s1() + 0.1) {
                continue;
            }
            double d = Math.abs(road.lat() - l.lat());
            if (d < bestD) {
                bestD = d;
                bestIdx = i;
            }
        }
        if (bestIdx < 0) {
            return false;
        }
        lines.remove(bestIdx);
        road.node().markingsChanged();
        return true;
    }

    // Fügt eine Linie ein und überschreibt dabei überlappende Teile bestehender Linien derselben Spur
    public static void addLine(List<RoadNodeBlockEntity.Line> lines, RoadNodeBlockEntity.Line n) {
        List<RoadNodeBlockEntity.Line> result = new ArrayList<>();
        for (RoadNodeBlockEntity.Line l : lines) {
            boolean sameLane = Math.abs(l.lat() - n.lat()) < 0.001;
            if (!sameLane || l.s1() <= n.s0() || l.s0() >= n.s1()) {
                result.add(l);
                continue;
            }
            if (l.s0() < n.s0()) {
                result.add(l.sub(l.s0(), n.s0()));
            }
            if (l.s1() > n.s1()) {
                result.add(l.sub(n.s1(), l.s1()));
            }
        }
        result.add(n);
        lines.clear();
        lines.addAll(result);
    }
}
