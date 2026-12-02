/*
 * This file is a part of Telegram X
 * Copyright © 2014 (tgx-android@pm.me)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */
package org.thunderdog.challegram.util;

import android.graphics.Path;
import android.graphics.PathMeasure;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Based on morphicons (https://github.com/guillermolg00/morphicons), MIT License.
 */
public final class PathMorph {
  private static final float CORNER_THRESHOLD = (float) (Math.PI / 8);
  private static final float LEN_WEIGHT = .35f;
  private static final float LAMBDA = .05f;
  private static final float GLOBAL_EPS = 5e-3f;
  private static final int CORNER_PROBE_STEPS = 512;

  private static final class Contour {
    final float[] pts;
    final boolean closed;

    Contour (float[] pts, boolean closed) {
      this.pts = pts;
      this.closed = closed;
    }
  }

  private static final class Item {
    float[] aC, bT;
    float caX, caY, cbX, cbY;
    float theta, lnSigma;
    boolean closed;
    boolean block;
    float offX, offY, driftX, driftY;
  }

  private final int n;
  private final List<Item> items = new ArrayList<>();

  public PathMorph (@NonNull Path from, @NonNull Path to, int sampleCount, boolean filled) {
    this.n = sampleCount;
    List<Contour> a = sample(from, sampleCount, filled);
    List<Contour> b = sample(to, sampleCount, filled);
    if (a.isEmpty() || b.isEmpty()) {
      throw new IllegalArgumentException();
    }
    for (int[] pair : pairUp(a, b)) {
      Contour ca = a.get(pair[0]);
      Contour cb = b.get(pair[1]);
      items.add(makeItem(ca.pts, cb.pts, ca.closed, cb.closed, !filled));
    }
    if (items.size() > 1) {
      applyGlobal();
    }
  }

  public void getPath (float t, @NonNull Path out) {
    out.rewind();
    for (Item it : items) {
      float s = (float) Math.exp(it.lnSigma * t);
      float angle = it.theta * t;
      float cos = (float) Math.cos(angle) * s;
      float sin = (float) Math.sin(angle) * s;
      float cx, cy;
      if (it.block) {
        cx = it.caX + it.driftX * t + (it.offX * cos - it.offY * sin - it.offX);
        cy = it.caY + it.driftY * t + (it.offX * sin + it.offY * cos - it.offY);
      } else {
        cx = it.caX + (it.cbX - it.caX) * t;
        cy = it.caY + (it.cbY - it.caY) * t;
      }
      for (int i = 0; i < n; i++) {
        float px = it.aC[2 * i] + (it.bT[2 * i] - it.aC[2 * i]) * t;
        float py = it.aC[2 * i + 1] + (it.bT[2 * i + 1] - it.aC[2 * i + 1]) * t;
        float x = cx + px * cos - py * sin;
        float y = cy + px * sin + py * cos;
        if (i == 0) {
          out.moveTo(x, y);
        } else {
          out.lineTo(x, y);
        }
      }
      if (it.closed) {
        out.close();
      }
    }
  }

  private static List<Contour> sample (Path path, int count, boolean filled) {
    List<Contour> out = new ArrayList<>();
    PathMeasure measure = new PathMeasure(path, false);
    do {
      float length = measure.getLength();
      if (length > 0f) {
        boolean closed = measure.isClosed();
        float[] pts = resample(measure, length, closed, count);
        if (filled && closed && signedArea(pts) < 0f) {
          pts = reversePts(pts);
        }
        out.add(new Contour(pts, closed));
      }
    } while (measure.nextContour());
    return out;
  }

  private static float[] resample (PathMeasure measure, float length, boolean closed, int count) {
    List<Float> anchors = new ArrayList<>();
    anchors.add(0f);
    float[] pos = new float[2];
    float[] tan = new float[2];
    float[] prevTan = new float[2];
    measure.getPosTan(0f, pos, prevTan);
    float[] firstTan = prevTan.clone();
    for (int i = 1; i < CORNER_PROBE_STEPS; i++) {
      float d = length * i / CORNER_PROBE_STEPS;
      measure.getPosTan(d, pos, tan);
      if (angleBetween(prevTan, tan) > CORNER_THRESHOLD) {
        anchors.add(d);
      }
      prevTan[0] = tan[0];
      prevTan[1] = tan[1];
    }
    if (closed && angleBetween(prevTan, firstTan) <= CORNER_THRESHOLD && anchors.size() > 1) {
      anchors.remove(0);
      anchors.add(0, anchors.remove(anchors.size() - 1) - length);
    }
    float start = anchors.get(0);
    float end = closed ? start + length : length;
    anchors.add(end);

    int runs = anchors.size() - 1;
    int intervals = closed ? count : count - 1;
    int[] perRun = apportion(anchors, runs, intervals, end - start);

    float[] pts = new float[2 * count];
    int k = 0;
    for (int r = 0; r < runs && k < count; r++) {
      float from = anchors.get(r);
      float to = anchors.get(r + 1);
      for (int j = 0; j < perRun[r] && k < count; j++) {
        float d = from + (to - from) * j / perRun[r];
        measure.getPosTan(wrap(d, length), pos, null);
        pts[2 * k] = pos[0];
        pts[2 * k + 1] = pos[1];
        k++;
      }
    }
    if (k < count) {
      measure.getPosTan(wrap(end, length), pos, null);
      for (; k < count; k++) {
        pts[2 * k] = pos[0];
        pts[2 * k + 1] = pos[1];
      }
    }
    return pts;
  }

  private static float wrap (float d, float length) {
    d %= length;
    return d < 0f ? d + length : d;
  }

  private static int[] apportion (List<Float> anchors, int runs, int intervals, float total) {
    int[] perRun = new int[runs];
    float[] remainders = new float[runs];
    int assigned = 0;
    int available = Math.max(0, intervals - runs);
    for (int r = 0; r < runs; r++) {
      float share = available * (anchors.get(r + 1) - anchors.get(r)) / total;
      perRun[r] = 1 + (int) share;
      remainders[r] = share - (int) share;
      assigned += perRun[r];
    }
    while (assigned < intervals) {
      int best = 0;
      for (int r = 1; r < runs; r++) {
        if (remainders[r] > remainders[best]) {
          best = r;
        }
      }
      perRun[best]++;
      remainders[best] = -1f;
      assigned++;
    }
    return perRun;
  }

  private static float angleBetween (float[] a, float[] b) {
    double dot = a[0] * b[0] + a[1] * b[1];
    double cross = a[0] * b[1] - a[1] * b[0];
    return (float) Math.abs(Math.atan2(cross, dot));
  }

  private static float signedArea (float[] p) {
    int count = p.length / 2;
    float area = 0f;
    for (int i = 0; i < count; i++) {
      int j = (i + 1) % count;
      area += p[2 * i] * p[2 * j + 1] - p[2 * j] * p[2 * i + 1];
    }
    return area / 2f;
  }

  private static float[] centroid (float[] p) {
    int count = p.length / 2;
    float cx = 0f, cy = 0f;
    for (int i = 0; i < count; i++) {
      cx += p[2 * i];
      cy += p[2 * i + 1];
    }
    return new float[] {cx / count, cy / count};
  }

  private static float polyLength (float[] p) {
    int count = p.length / 2;
    float length = 0f;
    for (int i = 1; i < count; i++) {
      length += (float) Math.hypot(p[2 * i] - p[2 * i - 2], p[2 * i + 1] - p[2 * i - 1]);
    }
    return length;
  }

  private static float[] reversePts (float[] p) {
    int count = p.length / 2;
    float[] out = new float[p.length];
    for (int i = 0; i < count; i++) {
      out[2 * i] = p[2 * (count - 1 - i)];
      out[2 * i + 1] = p[2 * (count - 1 - i) + 1];
    }
    return out;
  }

  private static float[] rotatePts (float[] p, int offset) {
    int count = p.length / 2;
    float[] out = new float[p.length];
    for (int i = 0; i < count; i++) {
      int j = (i + offset) % count;
      out[2 * i] = p[2 * j];
      out[2 * i + 1] = p[2 * j + 1];
    }
    return out;
  }

  private static float[] procrustes (float[] a, float[] b, float[] ca, float[] cb) {
    int count = a.length / 2;
    double sxx = 0, sxy = 0, syx = 0, syy = 0, na = 0, nb = 0;
    for (int i = 0; i < count; i++) {
      double ax = a[2 * i] - ca[0], ay = a[2 * i + 1] - ca[1];
      double bx = b[2 * i] - cb[0], by = b[2 * i + 1] - cb[1];
      sxx += ax * bx;
      syy += ay * by;
      sxy += ax * by;
      syx += ay * bx;
      na += ax * ax + ay * ay;
      nb += bx * bx + by * by;
    }
    double theta = Math.atan2(sxy - syx, sxx + syy);
    double num = Math.cos(theta) * (sxx + syy) + Math.sin(theta) * (sxy - syx);
    double sigma = na > 1e-12 ? num / na : 1;
    if (!(sigma > 1e-6)) {
      sigma = 1e-6;
    }
    double res2 = Math.max(0, sigma * sigma * na - 2 * sigma * num + nb);
    double res = nb > 1e-12 ? Math.sqrt(res2 / nb) : 0;
    return new float[] {(float) theta, (float) sigma, (float) res};
  }

  private static Item makeItem (float[] aPts, float[] bPts, boolean aClosed, boolean bClosed, boolean allowReverse) {
    float[] ca = centroid(aPts);
    float[] cb = centroid(bPts);
    boolean varyA = aClosed && !bClosed;
    float[] base = varyA ? aPts : bPts;
    int offsets = aClosed || bClosed ? base.length / 2 : 1;
    float bestScore = Float.POSITIVE_INFINITY;
    float[] best = base;
    float[] sim = {0f, 1f, 0f};
    for (int dir = 0; dir < (allowReverse ? 2 : 1); dir++) {
      float[] walk = dir != 0 ? reversePts(base) : base;
      for (int offset = 0; offset < offsets; offset++) {
        float[] candidate = offset != 0 ? rotatePts(walk, offset) : walk;
        float[] s = varyA ? procrustes(candidate, bPts, ca, cb) : procrustes(aPts, candidate, ca, cb);
        float score = s[2] + LAMBDA * Math.abs(s[0]) / (float) Math.PI;
        if (score < bestScore) {
          bestScore = score;
          best = candidate;
          sim = s;
        }
      }
    }
    float[] a = varyA ? best : aPts;
    float[] b = varyA ? bPts : best;
    int count = a.length / 2;
    Item it = new Item();
    it.aC = new float[a.length];
    it.bT = new float[a.length];
    float cos = (float) Math.cos(-sim[0]);
    float sin = (float) Math.sin(-sim[0]);
    for (int i = 0; i < count; i++) {
      it.aC[2 * i] = a[2 * i] - ca[0];
      it.aC[2 * i + 1] = a[2 * i + 1] - ca[1];
      float bx = b[2 * i] - cb[0];
      float by = b[2 * i + 1] - cb[1];
      it.bT[2 * i] = (bx * cos - by * sin) / sim[1];
      it.bT[2 * i + 1] = (bx * sin + by * cos) / sim[1];
    }
    it.caX = ca[0];
    it.caY = ca[1];
    it.cbX = cb[0];
    it.cbY = cb[1];
    it.theta = sim[0];
    it.lnSigma = (float) Math.log(sim[1]);
    it.closed = aClosed && bClosed;
    return it;
  }

  private void applyGlobal () {
    int total = items.size() * n;
    float[] ga = new float[2 * total];
    float[] gb = new float[2 * total];
    for (int k = 0; k < items.size(); k++) {
      Item it = items.get(k);
      float s = (float) Math.exp(it.lnSigma);
      float cos = (float) Math.cos(it.theta) * s;
      float sin = (float) Math.sin(it.theta) * s;
      for (int i = 0; i < n; i++) {
        ga[2 * (k * n + i)] = it.aC[2 * i] + it.caX;
        ga[2 * (k * n + i) + 1] = it.aC[2 * i + 1] + it.caY;
        gb[2 * (k * n + i)] = it.cbX + it.bT[2 * i] * cos - it.bT[2 * i + 1] * sin;
        gb[2 * (k * n + i) + 1] = it.cbY + it.bT[2 * i] * sin + it.bT[2 * i + 1] * cos;
      }
    }
    float[] gca = centroid(ga);
    float[] g = procrustes(ga, gb, gca, centroid(gb));
    if (g[2] >= GLOBAL_EPS) {
      return;
    }
    float cos = (float) Math.cos(-g[0]);
    float sin = (float) Math.sin(-g[0]);
    float s1 = g[1];
    float c1 = (float) Math.cos(g[0]) * s1;
    float n1 = (float) Math.sin(g[0]) * s1;
    for (int k = 0; k < items.size(); k++) {
      Item it = items.get(k);
      for (int i = 0; i < n; i++) {
        float bx = gb[2 * (k * n + i)] - it.cbX;
        float by = gb[2 * (k * n + i) + 1] - it.cbY;
        it.bT[2 * i] = (bx * cos - by * sin) / g[1];
        it.bT[2 * i + 1] = (bx * sin + by * cos) / g[1];
      }
      it.theta = g[0];
      it.lnSigma = (float) Math.log(g[1]);
      float ox = it.caX - gca[0];
      float oy = it.caY - gca[1];
      float rx = ox * c1 - oy * n1 - ox;
      float ry = ox * n1 + oy * c1 - oy;
      it.block = true;
      it.offX = ox;
      it.offY = oy;
      it.driftX = it.cbX - it.caX - rx;
      it.driftY = it.cbY - it.caY - ry;
    }
  }

  private static List<int[]> pairUp (List<Contour> a, List<Contour> b) {
    boolean aLarger = a.size() >= b.size();
    List<Contour> large = aLarger ? a : b;
    List<Contour> small = aLarger ? b : a;
    float[][] cost = new float[large.size()][small.size()];
    for (int i = 0; i < large.size(); i++) {
      float[] ci = centroid(large.get(i).pts);
      float li = polyLength(large.get(i).pts);
      for (int j = 0; j < small.size(); j++) {
        float[] cj = centroid(small.get(j).pts);
        cost[i][j] = (float) Math.hypot(ci[0] - cj[0], ci[1] - cj[1]) + LEN_WEIGHT * Math.abs(li - polyLength(small.get(j).pts));
      }
    }
    int[] target = new int[large.size()];
    boolean[] usedLarge = new boolean[large.size()];
    boolean[] coveredSmall = new boolean[small.size()];
    for (int round = 0; round < small.size(); round++) {
      int bestI = -1, bestJ = -1;
      for (int i = 0; i < large.size(); i++) {
        if (usedLarge[i]) {
          continue;
        }
        for (int j = 0; j < small.size(); j++) {
          if (!coveredSmall[j] && (bestI == -1 || cost[i][j] < cost[bestI][bestJ])) {
            bestI = i;
            bestJ = j;
          }
        }
      }
      usedLarge[bestI] = true;
      coveredSmall[bestJ] = true;
      target[bestI] = bestJ;
    }
    for (int i = 0; i < large.size(); i++) {
      if (!usedLarge[i]) {
        int best = 0;
        for (int j = 1; j < small.size(); j++) {
          if (cost[i][j] < cost[i][best]) {
            best = j;
          }
        }
        target[i] = best;
      }
    }
    List<int[]> pairs = new ArrayList<>(large.size());
    for (int i = 0; i < large.size(); i++) {
      pairs.add(aLarger ? new int[] {i, target[i]} : new int[] {target[i], i});
    }
    return pairs;
  }
}
