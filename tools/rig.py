"""
Disaster Remote first-person rig: geometry + animation authoring.

Coordinates are Blockbench model space in pixels (1/16 block), laid out as first-person view space:
+X right, +Y up, +Z towards the camera; the camera sits at the origin looking down -Z.
"""
import math
import numpy as np

# ----------------------------------------------------------------------------- math helpers

def rx(a):
    a = math.radians(a); c, s = math.cos(a), math.sin(a)
    return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])

def ry(a):
    a = math.radians(a); c, s = math.cos(a), math.sin(a)
    return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])

def rz(a):
    a = math.radians(a); c, s = math.cos(a), math.sin(a)
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])

def euler(r):
    """Blockbench 'ZYX' order: M = Rz * Ry * Rx."""
    return rz(r[2]) @ ry(r[1]) @ rx(r[0])

def v(*a):
    return np.array(a, dtype=float)

# ----------------------------------------------------------------------------- device layout

DEVICE_REST_POS = v(4.3, -3.9, -12.6)
DEVICE_REST_ROT = v(-26.0, -19.0, 4.0)
BUTTON_LOCAL = v(0.0, -1.6, 1.62)          # top centre of the red cap
FACE_NORMAL_LOCAL = v(0, 0, 1)
GRIP_LOCAL = v(0.9, -3.7, -0.5)            # where the right palm wraps the device
ARM_LEN = 11.0                              # shoulder -> palm centre
FINGER_LEN = 3.0
FINGER_LATERAL = v(1.0, 0, -1.5)            # finger root offset inside the left arm (arm-local)

# cubes: (name, from, to, materials(dict face->material) or single material, inflate)
DEVICE_CUBES = [
    ("shell",        (-2.5, -4.0, -0.75), (2.5, 4.0, 0.75), {"north": "shell_back", "south": "shell_front_rim", "east": "shell_side", "west": "shell_side", "up": "shell_top", "down": "shell_bottom"}),
    ("face_plate",   (-2.2, -3.7, 0.75), (2.2, 3.7, 0.85), {"south": "face_plate", "*": "edge_light"}),
    ("screen_bezel", (-2.0, 0.35, 0.85), (2.0, 3.5, 0.92), {"south": "bezel", "*": "edge_dark"}),
    ("button_guard", (-1.45, -2.95, 0.85), (1.45, -0.25, 1.08), {"south": "guard", "*": "guard_side"}),
    ("grip_l",       (-2.72, -3.4, -0.6), (-2.5, 2.4, 0.6), "rubber"),
    ("grip_r",       (2.5, -3.4, -0.6), (2.72, 2.4, 0.6), "rubber"),
    ("bottom_cap",   (-2.3, -4.35, -0.62), (2.3, -4.0, 0.62), {"down": "cap_bottom", "*": "cap"}),
    ("top_cap",      (-2.3, 4.0, -0.62), (2.3, 4.25, 0.62), {"up": "vent", "*": "cap"}),
    ("antenna",      (1.45, 4.25, -0.3), (2.05, 6.1, 0.3), {"up": "antenna_top", "*": "antenna"}),
    ("battery_door", (-2.0, -3.1, -0.86), (2.0, 2.2, -0.75), {"north": "battery", "*": "edge_dark"}),
    ("clip",         (-0.6, -1.0, -1.05), (0.6, 2.6, -0.86), {"north": "clip", "*": "edge_light"}),
    ("screw_tl",     (-2.05, 3.2, 0.85), (-1.65, 3.6, 0.95), "screw"),
    ("screw_tr",     (1.65, 3.2, 0.85), (2.05, 3.6, 0.95), "screw"),
    ("screw_bl",     (-2.05, -3.6, 0.85), (-1.65, -3.2, 0.95), "screw"),
    ("screw_br",     (1.65, -3.6, 0.85), (2.05, -3.2, 0.95), "screw"),
    ("speaker",      (-1.6, -3.55, 0.85), (-0.2, -3.15, 0.9), "speaker"),
    ("dial",         (0.6, -3.62, 0.85), (1.4, -3.08, 1.02), {"south": "dial", "*": "dial_side"}),
]
SCREEN_CUBE = ("screen", (-1.8, 0.55, 0.92), (1.8, 3.3, 0.94), {"south": "screen", "*": "edge_dark"})
BUTTON_CUBES = [
    ("button_cap",  (-1.0, -2.5, 1.08), (1.0, -0.7, 1.5), {"south": "button_top", "*": "button_side"}),
    ("button_dome", (-0.75, -2.25, 1.5), (0.75, -0.95, 1.62), {"south": "button_dome", "*": "button_side"}),
]
LED_CUBES = [
    ("led_power", (-1.7, -0.2, 0.85), (-1.3, 0.15, 0.97), "led_green"),
    ("led_alert", (1.3, -0.2, 0.85), (1.7, 0.15, 0.97), "led_red"),
    ("antenna_led", (1.55, 6.1, -0.2), (1.95, 6.45, 0.2), "led_red"),
]

# ----------------------------------------------------------------------------- arms
# Arm cube extends along -Y from the shoulder pivot. Face mapping to player skin regions (64x64 skin).
SKIN = {
    "right": {"up": (44, 16, 4, 4), "down": (48, 16, 4, 4), "east": (40, 20, 4, 12), "north": (44, 20, 4, 12), "west": (48, 20, 4, 12), "south": (52, 20, 4, 12)},
    "left":  {"up": (36, 48, 4, 4), "down": (40, 48, 4, 4), "west": (32, 52, 4, 12), "north": (36, 52, 4, 12), "east": (40, 52, 4, 12), "south": (44, 52, 4, 12)},
    "right_sleeve": {"up": (44, 32, 4, 4), "down": (48, 32, 4, 4), "east": (40, 36, 4, 12), "north": (44, 36, 4, 12), "west": (48, 36, 4, 12), "south": (52, 36, 4, 12)},
    "left_sleeve":  {"up": (52, 48, 4, 4), "down": (56, 48, 4, 4), "west": (48, 52, 4, 12), "north": (52, 52, 4, 12), "east": (56, 52, 4, 12), "south": (60, 52, 4, 12)},
    "finger": {"up": (36, 63, 1, 1), "down": (41, 49, 1, 1), "east": (36, 61, 1, 3), "north": (37, 61, 1, 3), "west": (38, 61, 1, 3), "south": (39, 61, 1, 3)},
}

def solve_arm(shoulder_nominal, hand_target, length=ARM_LEN):
    """Returns (shoulder, rotation) so that the arm (along local -Y) ends at hand_target."""
    d = hand_target - shoulder_nominal
    u = d / np.linalg.norm(d)
    shoulder = hand_target - u * length
    a = math.degrees(math.acos(max(-1, min(1, -u[1]))))
    sa = math.sin(math.radians(a))
    b = math.degrees(math.atan2(-u[0] / max(sa, 1e-6), -u[2] / max(sa, 1e-6))) if sa > 1e-6 else 0.0
    return shoulder, v(a, b, 0.0)

RIGHT_SHOULDER = v(11.5, -16.5, -2.5)
LEFT_SHOULDER = v(-13.5, -10.5, -1.5)
LEFT_HIDDEN = v(-12.0, -15.5, -6.0)

def device_point(local, pos, rot):
    return pos + euler(rot) @ local

def right_hand_for(pos, rot):
    return device_point(GRIP_LOCAL, pos, rot)

def finger_hand_target(tip, shoulder_nominal):
    """Palm position so that the extended index finger tip lands on `tip`."""
    hand = tip.copy()
    for _ in range(6):
        sh, r = solve_arm(shoulder_nominal, hand)
        M = euler(r)
        root = hand + M @ (FINGER_LATERAL + v(0, -1.0, 0))
        tip_now = root + M @ v(0, -FINGER_LEN, 0)
        hand = hand + (tip - tip_now)
    return hand

# ----------------------------------------------------------------------------- animation authoring

def button_world(pos, rot, depth=0.0):
    return device_point(BUTTON_LOCAL + v(0, 0, -depth), pos, rot)

def normal_world(rot):
    return euler(rot) @ FACE_NORMAL_LOCAL

P0, R0 = DEVICE_REST_POS, DEVICE_REST_ROT
POCKET_P, POCKET_R = v(10.5, -19.5, -7.5), v(-82, -52, 42)

def press_pose():
    return P0 + v(-0.9, 0.45, 0.35), R0 + v(4, 11, -3)

def clips():
    """Each clip: dict(length, loop, device=[(t,pos,rot,scale)], right=[(t, target|'grip')], left=[(t, target|None)],
    finger=[(t, curl)], button=[(t, depth)], timeline={t: event}, interp)"""
    C = {}
    C["equip"] = dict(length=0.9, loop=False, interp="catmullrom",
        device=[(0.0, POCKET_P, POCKET_R, 0), (0.27, POCKET_P, POCKET_R, 0), (0.3, POCKET_P, POCKET_R, 1),
                (0.46, v(8.2, -12.5, -10.2), v(-62, -40, 26), 1), (0.63, v(5.6, -6.6, -12.6), v(-31, -24, 8), 1),
                (0.76, P0 + v(-0.15, 0.25, -0.1), R0 + v(2.5, 1.0, -0.8), 1), (0.9, P0, R0, 1)],
        right=[(0.0, v(6.0, -9.5, -14.0)), (0.12, v(7.5, -13.0, -11.5)), (0.27, POCKET_P + v(0, 1, 0)), (0.3, "grip"), (0.9, "grip")],
        left=[(0.0, None), (0.9, None)], finger=[(0.0, -80), (0.9, -80)], button=[(0.0, 0), (0.9, 0)],
        timeline={0.05: "pocket", 0.3: "pull", 0.82: "settle"})
    C["unequip"] = dict(length=0.5, loop=False, interp="catmullrom",
        device=[(0.0, P0, R0, 1), (0.2, v(6.6, -9.2, -12.0), v(-42, -30, 14), 1), (0.42, POCKET_P, POCKET_R, 1), (0.45, POCKET_P, POCKET_R, 0), (0.5, POCKET_P, POCKET_R, 0)],
        right=[(0.0, "grip"), (0.42, "grip"), (0.5, POCKET_P + v(-1, 1, -1))],
        left=[(0.0, None), (0.5, None)], finger=[(0.0, -80), (0.5, -80)], button=[(0.0, 0), (0.5, 0)],
        timeline={0.1: "pocket"})
    C["idle"] = dict(length=4.0, loop=True, interp="catmullrom",
        device=[(0.0, P0, R0, 1), (1.0, P0 + v(0.05, 0.12, 0.05), R0 + v(0.6, 0.3, -0.3), 1), (2.0, P0 + v(0.0, 0.2, 0.0), R0 + v(1.0, 0, 0), 1),
                (3.0, P0 + v(-0.05, 0.09, -0.04), R0 + v(0.4, -0.3, 0.3), 1), (4.0, P0, R0, 1)],
        right=[(t, "grip") for t in (0.0, 1.0, 2.0, 3.0, 4.0)], left=[(0.0, None), (4.0, None)],
        finger=[(0.0, -80), (4.0, -80)], button=[(0.0, 0), (4.0, 0)], timeline={})
    pp, pr = press_pose()
    n = normal_world(pr)
    C["press"] = dict(length=0.75, loop=False, interp="catmullrom",
        device=[(0.0, P0, R0, 1), (0.15, pp, pr, 1), (0.42, pp, pr, 1), (0.47, pp + v(0, -0.12, -0.3), pr + v(1.2, 0, 0), 1), (0.6, pp, pr, 1), (0.75, pp, pr, 1)],
        right=[(t, "grip") for t in (0.0, 0.15, 0.42, 0.47, 0.6, 0.75)],
        left=[(0.0, None), (0.2, ("tip", button_world(pp, pr) + n * 4.5)), (0.36, ("tip", button_world(pp, pr) + n * 1.0)),
              (0.44, ("tip", button_world(pp, pr, 0.42) + n * 0.05)), (0.75, ("tip", button_world(pp, pr, 0.42) + n * 0.05))],
        finger=[(0.0, -80), (0.18, -4), (0.36, 0), (0.75, 0)],
        button=[(0.0, 0), (0.40, 0), (0.45, 0.42), (0.75, 0.42)],
        timeline={0.1: "reach", 0.43: "click", 0.5: "screen_on", 0.62: "open_menu"})
    C["release"] = dict(length=0.45, loop=False, interp="catmullrom",
        device=[(0.0, pp, pr, 1), (0.3, P0, R0, 1), (0.45, P0, R0, 1)],
        right=[(t, "grip") for t in (0.0, 0.3, 0.45)],
        left=[(0.0, ("tip", button_world(pp, pr, 0.42) + n * 0.05)), (0.1, ("tip", button_world(pp, pr) + n * 2.2)), (0.45, None)],
        finger=[(0.0, 0), (0.22, -10), (0.45, -80)],
        button=[(0.0, 0.42), (0.07, -0.06), (0.13, 0.02), (0.2, 0)],
        timeline={0.02: "release"})
    C["inspect"] = dict(length=2.8, loop=False, interp="catmullrom",
        device=[(0.0, P0, R0, 1), (0.55, P0 + v(-2.6, 1.7, 1.4), v(-8, -78, 6), 1), (1.15, P0 + v(-2.4, 2.0, 1.6), v(-4, -165, 2), 1),
                (1.6, P0 + v(-2.3, 2.1, 1.5), v(-12, -175, -3), 1), (2.2, P0 + v(-1.0, 0.6, 0.6), v(-34, -8, 10), 1), (2.8, P0, R0, 1)],
        right=[(t, "grip") for t in (0.0, 0.55, 1.15, 1.6, 2.2, 2.8)], left=[(0.0, None), (2.8, None)],
        finger=[(0.0, -80), (2.8, -80)], button=[(0.0, 0), (2.8, 0)], timeline={0.4: "turn", 1.9: "turn"})
    C["activate"] = dict(length=0.7, loop=False, interp="catmullrom",
        device=[(0.0, P0, R0, 1), (0.1, P0 + v(-0.3, 0.6, 0.9), R0 + v(-4, 4, 0), 1), (0.28, P0 + v(-0.25, 0.55, 0.8), R0 + v(-3.5, 4, 1.5), 1),
                (0.32, P0 + v(-0.1, 0.65, 0.8), R0 + v(-4.5, 3, -1.5), 1), (0.36, P0 + v(-0.3, 0.5, 0.85), R0 + v(-3, 4.5, 1), 1),
                (0.7, P0, R0, 1)],
        right=[(t, "grip") for t in (0.0, 0.1, 0.28, 0.32, 0.36, 0.7)], left=[(0.0, None), (0.7, None)],
        finger=[(0.0, -80), (0.7, -80)], button=[(0.0, 0), (0.7, 0)], timeline={0.05: "activate"})
    return C

# rest pose for arms (idle frame)
REST_RIGHT_SHOULDER, REST_RIGHT_ROT = solve_arm(RIGHT_SHOULDER, right_hand_for(P0, R0))
REST_LEFT_SHOULDER, REST_LEFT_ROT = solve_arm(LEFT_SHOULDER, LEFT_HIDDEN)
FINGER_REST_CURL = -80.0

def bake(clip):
    """Evaluates device keyframes then solves both arms at each keyframe time. Returns channels per bone
    as deltas from the rest pose (Blockbench animation semantics)."""
    out = {"device": {"position": [], "rotation": [], "scale": []}, "right_arm": {"position": [], "rotation": []},
           "left_arm": {"position": [], "rotation": []}, "left_finger": {"rotation": []}, "button": {"position": []}}
    dev = clip["device"]
    def dev_at(t):
        # piecewise linear (sufficient for arm solving at keyframe times)
        for i in range(len(dev) - 1):
            t0, p0, r0, s0 = dev[i]; t1, p1, r1, s1 = dev[i + 1]
            if t0 <= t <= t1:
                k = 0 if t1 == t0 else (t - t0) / (t1 - t0)
                return p0 + (p1 - p0) * k, r0 + (r1 - r0) * k
        return dev[-1][1], dev[-1][2]
    for t, p, r, s in dev:
        out["device"]["position"].append((t, p - P0))
        out["device"]["rotation"].append((t, r - R0))
        out["device"]["scale"].append((t, v(s, s, s)))
    for t, target in clip["right"]:
        p, r = dev_at(t)
        tgt = right_hand_for(p, r) if isinstance(target, str) else target
        sh, rot = solve_arm(RIGHT_SHOULDER, tgt)
        out["right_arm"]["position"].append((t, sh - REST_RIGHT_SHOULDER))
        out["right_arm"]["rotation"].append((t, rot - REST_RIGHT_ROT))
    for t, target in clip["left"]:
        if target is None:
            sh, rot = solve_arm(LEFT_SHOULDER, LEFT_HIDDEN)
        else:
            hand = finger_hand_target(target[1], LEFT_SHOULDER)
            sh, rot = solve_arm(LEFT_SHOULDER, hand)
        out["left_arm"]["position"].append((t, sh - REST_LEFT_SHOULDER))
        out["left_arm"]["rotation"].append((t, rot - REST_LEFT_ROT))
    for t, curl in clip["finger"]:
        out["left_finger"]["rotation"].append((t, v(curl - FINGER_REST_CURL, 0, 0)))
    for t, d in clip["button"]:
        out["button"]["position"].append((t, v(0, 0, -d)))
    # unwrap euler jumps so interpolation takes the short way
    for bone in ("right_arm", "left_arm", "device"):
        rots = out[bone]["rotation"]
        for i in range(1, len(rots)):
            prev = rots[i - 1][1]; cur = rots[i][1].copy()
            for k in range(3):
                while cur[k] - prev[k] > 180: cur[k] -= 360
                while cur[k] - prev[k] < -180: cur[k] += 360
            rots[i] = (rots[i][0], cur)
    return out
