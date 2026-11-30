package com.cataclysm.disasters.client.anim;

/** Animated transform of one bone: position offset (px), rotation delta (deg), scale. */
public final class BonePose {
    public float px, py, pz, rx, ry, rz, sx = 1, sy = 1, sz = 1;

    public BonePose set(BonePose o) {
        px = o.px; py = o.py; pz = o.pz; rx = o.rx; ry = o.ry; rz = o.rz; sx = o.sx; sy = o.sy; sz = o.sz; return this;
    }

    public BonePose reset() { px = py = pz = rx = ry = rz = 0; sx = sy = sz = 1; return this; }

    public static BonePose lerp(BonePose a, BonePose b, float t, BonePose out) {
        out.px = a.px + (b.px - a.px) * t; out.py = a.py + (b.py - a.py) * t; out.pz = a.pz + (b.pz - a.pz) * t;
        out.rx = a.rx + (b.rx - a.rx) * t; out.ry = a.ry + (b.ry - a.ry) * t; out.rz = a.rz + (b.rz - a.rz) * t;
        out.sx = a.sx + (b.sx - a.sx) * t; out.sy = a.sy + (b.sy - a.sy) * t; out.sz = a.sz + (b.sz - a.sz) * t;
        return out;
    }
}
