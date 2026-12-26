package com.sculkcrafterthefirst.motorways;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;

// Geometrie eines Bordsteins: die Teile der von der Straße berührten Blöcke, die außerhalb des Straßenbands liegen
public class CurbMesh {
    // Unterteilung jedes Blocks (16 = Minecraft-Pixel)
    public static final int N = 16;

    // {x0, z0, x1, z1, y, fx0, fz0}: Oberseiten relativ zum Knoten; fx0/fz0 = Position im Block (0..1)
    public final List<float[]> tops = new ArrayList<>();
    // {xa, za, xb, zb, y, fa, nx, nz}: senkrechte Wände; fa = Position entlang der Wand im Block (0..1)
    public final List<float[]> walls = new ArrayList<>();

    private static long key(int gx, int gz) {
        return ((long) gx << 32) | (gz & 0xFFFFFFFFL);
    }

    public static CurbMesh build(BlockPos node, RoadNodeBlockEntity.Road road, RoadNodeBlockEntity.Curb curb) {
        CurbMesh mesh = new CurbMesh();
        RoadCurve curve = road.curve(node);
        double half = road.width / 2.0;
        int segs = curve.count - 1;
        double step = curve.length / segs;

        // Straßenverlauf als Strecken in Weltkoordinaten
        double[] ax = new double[segs];
        double[] az = new double[segs];
        double[] ex = new double[segs];
        double[] ez = new double[segs];
        double[] ln = new double[segs];
        for (int i = 0; i < segs; i++) {
            ax[i] = node.getX() + curve.x[i];
            az[i] = node.getZ() + curve.z[i];
            ex[i] = curve.x[i + 1] - curve.x[i];
            ez[i] = curve.z[i + 1] - curve.z[i];
            ln[i] = Math.hypot(ex[i], ez[i]);
        }

Set<BlockPos> roadCells = RoadCollision.cells(node, curve, road.width).keySet();
double maxWidth = Config.CURB_MAX_WIDTH_PIXELS.get() / 16.0;
int ring = (int) Math.ceil(maxWidth) + 1;
Set<BlockPos> cells = new HashSet<>();

Set<BlockPos> roadCells = RoadCollision.cells(node, curve, road.width).keySet();
int ring = (int) Math.ceil(maxWidth) + 1;
Set<BlockPos> cells = new HashSet<>();

for (BlockPos cell : roadCells) {
    for (int dx = -ring; dx <= ring; dx++) {
        for (int dz = -ring; dz <= ring; dz++) {
            cells.add(new BlockPos(cell.getX() + dx, 0, cell.getZ() + dz));
        }
    }
}
        
        double inv = 1.0 / N;
        double margin = inv * Math.sqrt(2) / 2;
        Map<Long, Float> inside = new HashMap<>();
        float[] p = new float[5];
        double maxWidth = Config.CURB_MAX_WIDTH_PIXELS.get() / 8.0;

        // 1. Welche Teilpixel gehören zum Bordstein?
        for (BlockPos cell : cells) {
            double ccx = cell.getX() + 0.5;
            double ccz = cell.getZ() + 0.5;
            int[] cand = new int[segs];
            int cn = 0;
            for (int i = 0; i < segs; i++) {
                double mx = ax[i] + ex[i] / 2;
                double mz = az[i] + ez[i] / 2;
                if (Math.hypot(ccx - mx, ccz - mz) < ln[i] / 2 + half + 1.6) {
                    cand[cn++] = i;
                }
            }
            if (cn == 0) {
                continue;
            }
            for (int jz = 0; jz < N; jz++) {
                for (int jx = 0; jx < N; jx++) {
                    double px = cell.getX() + (jx + 0.5) * inv;
                    double pz = cell.getZ() + (jz + 0.5) * inv;

                    double bestAbs = Double.MAX_VALUE;
                    double bestLat = 0;
                    double bestS = 0;
                    boolean found = false;
                    for (int q = 0; q < cn; q++) {
                        int i = cand[q];
                        if (ln[i] < 1e-9) {
                            continue;
                        }
                        double f = ((px - ax[i]) * ex[i] + (pz - az[i]) * ez[i]) / (ln[i] * ln[i]);
                        if (f < 0 || f > 1) {
                            continue;
                        }
                        double lat = ((px - ax[i]) * (-ez[i]) + (pz - az[i]) * ex[i]) / ln[i];
                        if (Math.abs(lat) < bestAbs) {
                            bestAbs = Math.abs(lat);
                            bestLat = lat;
                            bestS = (i + f) * step;
                            found = true;
                        }
                    }
                    if (!found) {
                        continue;
                    }
                    if (bestS < curb.s0 || bestS > curb.s1) {
                        continue;
                    }
                    if ((bestLat >= 0 ? 1 : -1) != curb.side) {
                        continue;
                    }
                    // Liegt das Teilpixel komplett unter der Straße, gehört es nicht zum Bordstein
                    if (bestAbs <= half - margin) {
                        continue;
                    }
                    // Nicht weiter als die maximale Breite vom Straßenrand entfernt
                    if (bestAbs > half + maxWidth) {
                        continue;
                    }
                    curve.at(bestS, p);
                    inside.put(key(cell.getX() * N + jx, cell.getZ() * N + jz), p[1]);
                }
            }
        }

        // 2. Oberseiten: Teilpixel einer Zeile zu Streifen zusammenfassen
        for (BlockPos cell : cells) {
            int bx = cell.getX() * N;
            int bz = cell.getZ() * N;
            for (int jz = 0; jz < N; jz++) {
                int runStart = -1;
                float runY = 0;
                for (int jx = 0; jx <= N; jx++) {
                    Float y = jx < N ? inside.get(key(bx + jx, bz + jz)) : null;
                    boolean extend = y != null && runStart >= 0 && Math.abs(y - runY) < 1e-4f;
                    if (runStart >= 0 && !extend) {
                        mesh.addTop(node, cell, runStart, jx, jz, runY);
                        runStart = -1;
                    }
                    if (y != null && runStart < 0) {
                        runStart = jx;
                        runY = y;
                    }
                }
            }
        }

        // 3. Wände dort, wo kein Nachbar-Teilpixel zum Bordstein gehört
        float finv = 1f / N;
        for (Map.Entry<Long, Float> e : inside.entrySet()) {
            long k = e.getKey();
            int gx = (int) (k >> 32);
            int gz = (int) k;
            float y = e.getValue();
            float wx = gx * finv - node.getX();
            float wz = gz * finv - node.getZ();
            float fx = Math.floorMod(gx, N) * finv;
            float fz = Math.floorMod(gz, N) * finv;
            if (!inside.containsKey(key(gx - 1, gz))) {
                mesh.walls.add(new float[] { wx, wz, wx, wz + finv, y, fz, -1, 0 });
            }
            if (!inside.containsKey(key(gx + 1, gz))) {
                mesh.walls.add(new float[] { wx + finv, wz, wx + finv, wz + finv, y, fz, 1, 0 });
            }
            if (!inside.containsKey(key(gx, gz - 1))) {
                mesh.walls.add(new float[] { wx, wz, wx + finv, wz, y, fx, 0, -1 });
            }
            if (!inside.containsKey(key(gx, gz + 1))) {
                mesh.walls.add(new float[] { wx, wz + finv, wx + finv, wz + finv, y, fx, 0, 1 });
            }
        }
        return mesh;
    }

    private void addTop(BlockPos node, BlockPos cell, int jx0, int jx1, int jz, float y) {
        float inv = 1f / N;
        float x0 = cell.getX() - node.getX() + jx0 * inv;
        float x1 = cell.getX() - node.getX() + jx1 * inv;
        float z0 = cell.getZ() - node.getZ() + jz * inv;
        float z1 = z0 + inv;
        tops.add(new float[] { x0, z0, x1, z1, y, jx0 * inv, jz * inv });
    }
}
