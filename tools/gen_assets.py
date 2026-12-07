"""
Builds every asset of the Natural Disasters mod:
  * blockbench/disaster_remote.bbmodel  - Blockbench project (geometry, textures, animations, effects timeline)
  * geo + animation JSON exported in Bedrock format (loaded at runtime by the mod's animation engine)
  * textures, particle definitions, GUI sprites, item model, sounds and sounds.json, language file
Run:  python3 tools/gen_assets.py
"""
import base64, io, json, math, os, sys, uuid
import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(__file__))
import rig, textures, sounds

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
ASSETS = os.path.join(ROOT, "src/main/resources/assets/natural_disasters")
BB_DIR = os.path.join(ROOT, "blockbench")
TEX = 128
DENSITY = 4  # texels per model pixel

def uid(): return str(uuid.uuid4())
def r3(a): return [round(float(x), 4) for x in a]

FACES = ["north", "east", "south", "west", "up", "down"]

def face_dims(size, face):
    sx, sy, sz = size
    return {"north": (sx, sy), "south": (sx, sy), "east": (sz, sy), "west": (sz, sy), "up": (sx, sz), "down": (sx, sz)}[face]

# ----------------------------------------------------------------------------- device atlas

def build_device(atlas, packer):
    cubes = []  # (bone, name, from, to, faces{face:(u,v,w,h)}, inflate)
    requests = []
    def add(bone, spec, offset):
        name, f, t, mats = spec
        f = rig.v(*f) + offset; t = rig.v(*t) + offset
        size = t - f
        faces = {}
        for face in FACES:
            mat = mats if isinstance(mats, str) else mats.get(face, mats.get("*"))
            if mat is None: continue
            fw, fh = face_dims(size, face)
            w, h = max(1, int(math.ceil(fw * DENSITY - 1e-6))), max(1, int(math.ceil(fh * DENSITY - 1e-6)))
            requests.append((faces, face, mat, w, h))
        cubes.append((bone, name, f, t, faces, 0.0))
    for c in rig.DEVICE_CUBES: add("device", c, rig.P0)
    add("screen", rig.SCREEN_CUBE, rig.P0)
    for c in rig.BUTTON_CUBES: add("button", c, rig.P0)
    for c in rig.LED_CUBES: add("leds", c, rig.P0)
    requests.sort(key=lambda r: (-r[4], -r[3]))
    for faces, face, mat, w, h in requests:
        u, vv = packer.place(w, h)
        atlas.paste(Image.fromarray(textures.clamp8(textures.paint(mat, w, h))), (u, vv))
        faces[face] = (u, vv, w, h)
    return cubes

def arm_cubes():
    out = []
    RS, LS = rig.REST_RIGHT_SHOULDER, rig.REST_LEFT_SHOULDER
    def skin_faces(key):
        return {f: (x * 2, y * 2, w * 2, h * 2) for f, (x, y, w, h) in rig.SKIN[key].items()}
    out.append(("right_arm", "right_arm", RS + rig.v(-2, -12, -2), RS + rig.v(2, 0, 2), skin_faces("right"), 0.0))
    out.append(("right_sleeve", "right_sleeve", RS + rig.v(-2, -12, -2), RS + rig.v(2, 0, 2), skin_faces("right_sleeve"), 0.25))
    out.append(("left_arm", "left_arm", LS + rig.v(-2, -12, -2), LS + rig.v(2, 0, 2), skin_faces("left"), 0.0))
    out.append(("left_sleeve", "left_sleeve", LS + rig.v(-2, -12, -2), LS + rig.v(2, 0, 2), skin_faces("left_sleeve"), 0.25))
    fp = finger_pivot()
    out.append(("left_finger", "index_finger", fp + rig.v(-0.5, -3, -0.5), fp + rig.v(0.5, 0, 0.5), skin_faces("finger"), 0.0))
    return out

def finger_pivot(): return rig.REST_LEFT_SHOULDER + rig.FINGER_LATERAL + rig.v(0, -12, 0)

BONES = [
    # name, parent, pivot, rotation, texture
    ("root", None, rig.v(0, 0, 0), rig.v(0, 0, 0), "device"),
    ("device", "root", rig.P0, rig.R0, "device"),
    ("screen", "device", rig.P0, rig.v(0, 0, 0), "device"),
    ("button", "device", rig.P0 + rig.v(0, -1.6, 1.08), rig.v(0, 0, 0), "device"),
    ("leds", "device", rig.P0, rig.v(0, 0, 0), "device"),
    ("right_arm", "root", None, None, "skin"),
    ("right_sleeve", "right_arm", None, rig.v(0, 0, 0), "skin_overlay"),
    ("left_arm", "root", None, None, "skin"),
    ("left_sleeve", "left_arm", None, rig.v(0, 0, 0), "skin_overlay"),
    ("left_finger", "left_arm", None, rig.v(rig.FINGER_REST_CURL, 0, 0), "skin"),
]

def bone_pivot(name):
    return {"right_arm": rig.REST_RIGHT_SHOULDER, "right_sleeve": rig.REST_RIGHT_SHOULDER, "left_arm": rig.REST_LEFT_SHOULDER,
            "left_sleeve": rig.REST_LEFT_SHOULDER, "left_finger": finger_pivot()}.get(name)

def bone_rot(name):
    return {"right_arm": rig.REST_RIGHT_ROT, "left_arm": rig.REST_LEFT_ROT}.get(name)

def resolved_bones():
    out = []
    for name, parent, piv, rot, tex in BONES:
        out.append((name, parent, piv if piv is not None else bone_pivot(name), rot if rot is not None else bone_rot(name), tex))
    return out

# ----------------------------------------------------------------------------- exports

def export_geo(cubes):
    bones = []
    for name, parent, piv, rot, tex in resolved_bones():
        b = {"name": name, "pivot": r3([-piv[0], piv[1], piv[2]])}
        if parent: b["parent"] = parent
        if any(abs(x) > 1e-6 for x in rot): b["rotation"] = r3([-rot[0], -rot[1], rot[2]])
        b["nd_texture"] = tex
        cl = []
        for bone, cname, f, t, faces, inflate in cubes:
            if bone != name: continue
            size = t - f
            c = {"origin": r3([-t[0], f[1], f[2]]), "size": r3(size),
                 "uv": {face: {"uv": [u, vv], "uv_size": [w, h]} for face, (u, vv, w, h) in faces.items()}}
            if inflate: c["inflate"] = inflate
            cl.append(c)
        if cl: b["cubes"] = cl
        bones.append(b)
    return {"format_version": "1.12.0", "minecraft:geometry": [{
        "description": {"identifier": "geometry.disaster_remote", "texture_width": TEX, "texture_height": TEX,
                        "visible_bounds_width": 4, "visible_bounds_height": 3, "visible_bounds_offset": [0, 0, 0]},
        "bones": bones}]}

def export_anims():
    anims = {}
    for name, clip in rig.clips().items():
        baked = rig.bake(clip)
        bones = {}
        for bone, chans in baked.items():
            bj = {}
            for ch, keys in chans.items():
                if not keys: continue
                kj = {}
                for tt, val in keys:
                    if ch == "rotation": out = [-val[0], -val[1], val[2]]
                    elif ch == "position": out = [-val[0], val[1], val[2]]
                    else: out = list(val)
                    kj[f"{tt:.4f}".rstrip("0").rstrip(".") if tt else "0.0"] = {"post": r3(out), "lerp_mode": clip["interp"]}
                bj[ch] = kj
            bones[bone] = bj
        a = {"loop": clip["loop"], "animation_length": clip["length"], "bones": bones}
        if clip["timeline"]: a["timeline"] = {f"{k:.4f}".rstrip("0").rstrip("."): v for k, v in clip["timeline"].items()}
        anims[f"animation.disaster_remote.{name}"] = a
    return {"format_version": "1.8.0", "animations": anims}

def png_b64(img):
    b = io.BytesIO(); img.save(b, "PNG"); return "data:image/png;base64," + base64.b64encode(b.getvalue()).decode()

def export_bbmodel(cubes, atlas, skin):
    elements, groups = [], {}
    tex_index = {"device": 0, "skin": 1, "skin_overlay": 1}
    bone_tex = {name: tex for name, _, _, _, tex in resolved_bones()}
    for bone, cname, f, t, faces, inflate in cubes:
        e = {"name": cname, "box_uv": False, "rescale": False, "locked": False, "render_order": "default", "allow_mirror_modeling": True,
             "from": r3(f), "to": r3(t), "autouv": 0, "color": 0, "inflate": inflate, "origin": r3(f), "rotation": [0, 0, 0],
             "faces": {face: {"uv": [u, vv, u + w, vv + h], "texture": tex_index[bone_tex[bone]]} for face, (u, vv, w, h) in faces.items()},
             "type": "cube", "uuid": uid()}
        elements.append(e)
        groups.setdefault(bone, []).append(e["uuid"])
    gnodes = {}
    for name, parent, piv, rot, tex in resolved_bones():
        gnodes[name] = {"name": name, "origin": r3(piv), "rotation": r3(rot), "color": 0, "uuid": uid(), "export": True,
                        "mirror_uv": False, "isOpen": True, "locked": False, "visibility": True, "autouv": 0, "children": list(groups.get(name, []))}
    roots = []
    for name, parent, *_ in resolved_bones():
        if parent: gnodes[parent]["children"].append(gnodes[name])
        else: roots.append(gnodes[name])
    animations = []
    for aname, clip in rig.clips().items():
        baked = rig.bake(clip)
        animators = {}
        for bone, chans in baked.items():
            kfs = []
            for ch, keys in chans.items():
                for tt, val in keys:
                    kfs.append({"channel": ch, "data_points": [{"x": round(float(val[0]), 4), "y": round(float(val[1]), 4), "z": round(float(val[2]), 4)}],
                                "uuid": uid(), "time": tt, "color": -1, "interpolation": clip["interp"]})
            animators[gnodes[bone]["uuid"]] = {"name": bone, "type": "bone", "keyframes": kfs}
        if clip["timeline"]:
            animators["effects"] = {"name": "Effects", "type": "effect", "keyframes": [
                {"channel": "timeline", "data_points": [{"script": ev}], "uuid": uid(), "time": tt, "color": -1, "interpolation": "linear"}
                for tt, ev in clip["timeline"].items()]}
        animations.append({"uuid": uid(), "name": f"animation.disaster_remote.{aname}", "loop": "loop" if clip["loop"] else "hold",
                           "override": False, "length": clip["length"], "snapping": 60, "selected": False, "anim_time_update": "",
                           "blend_weight": "", "start_delay": "", "loop_delay": "", "animators": animators})
    texs = [
        {"path": "", "name": "disaster_remote.png", "folder": "", "namespace": "", "id": "0", "width": TEX, "height": TEX, "uv_width": TEX, "uv_height": TEX,
         "particle": True, "render_mode": "default", "render_sides": "auto", "frame_time": 1, "visible": True, "mode": "bitmap", "saved": True, "uuid": uid(), "source": png_b64(atlas)},
        {"path": "", "name": "player_skin_reference.png", "folder": "", "namespace": "", "id": "1", "width": 64, "height": 64, "uv_width": TEX, "uv_height": TEX,
         "particle": False, "render_mode": "default", "render_sides": "auto", "frame_time": 1, "visible": True, "mode": "bitmap", "saved": True, "uuid": uid(), "source": png_b64(skin)},
    ]
    return {"meta": {"format_version": "4.10", "model_format": "bedrock", "box_uv": False}, "name": "disaster_remote",
            "model_identifier": "disaster_remote", "visible_box": [4, 3, 0], "variable_placeholders": "", "variable_placeholder_buttons": [],
            "timeline_setups": [], "unhandled_root_fields": {}, "resolution": {"width": TEX, "height": TEX},
            "elements": elements, "outliner": roots, "textures": texs, "animations": animations}

# ----------------------------------------------------------------------------- resources

def save(img, rel):
    p = os.path.join(ASSETS, "textures", rel); os.makedirs(os.path.dirname(p), exist_ok=True); img.save(p)

def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f: json.dump(data, f, indent=2)

PARTICLES = {
    "debris": [f"debris_{i}" for i in range(3)], "dust_cloud": [f"dust_{i}" for i in range(4)], "ash": [f"ash_{i}" for i in range(3)],
    "ember": ["ember"], "heavy_smoke": [f"smoke_{i}" for i in range(4)], "blizzard_snow": ["snow_0", "snow_1"], "sand_grain": ["sand"],
    "hail_shard": ["hail"], "storm_rain": ["rain"], "water_spray": ["spray"], "storm_leaf": ["leaf_0", "leaf_1"],
    "funnel_cloud": [f"funnel_{i}" for i in range(3)], "shockwave": ["shockwave"],
    "fire_tongue": [f"flame_{i}" for i in range(4)], "falling_rock": [f"rock_{i}" for i in range(3)],
}

SOUND_EVENTS = {
    "remote.click": ["remote/click"], "remote.release": ["remote/release"], "remote.beep": ["remote/beep"], "remote.hover": ["remote/hover"],
    "remote.activate": ["remote/activate"], "remote.countdown": ["remote/countdown"], "remote.pocket": ["remote/pocket"], "remote.denied": ["remote/denied"],
    "alert.siren": ["alert/siren"], "disaster.tornado": ["disaster/tornado"], "disaster.wind": ["disaster/wind"], "disaster.rain": ["disaster/rain"],
    "disaster.earthquake": ["disaster/earthquake"], "disaster.volcano_rumble": ["disaster/volcano_rumble"], "disaster.volcano_erupt": ["disaster/volcano_erupt"],
    "disaster.fire": ["disaster/fire"], "disaster.blizzard": ["disaster/blizzard"], "disaster.sandstorm": ["disaster/sandstorm"],
    "disaster.meteor_whoosh": ["disaster/meteor_whoosh"], "disaster.meteor_impact": ["disaster/meteor_impact"], "disaster.hail": ["disaster/hail"],
    "disaster.tsunami": ["disaster/tsunami"], "disaster.flood": ["disaster/flood"], "disaster.landslide": ["disaster/landslide"],
    "disaster.drought": ["disaster/drought"], "disaster.thunder": ["disaster/thunder"], "disaster.creak": ["disaster/creak"],
    "ui.countdown_tick": ["ui/countdown_tick"], "ui.countdown_riser": ["ui/countdown_riser"], "ui.countdown_go": ["ui/countdown_go"],
    "event.arrival": ["event/arrival"], "event.merge": ["event/merge"],
    **{f"accent.{a}": [f"accent/{a}"] for a in ("tornado", "thunder", "gust", "wave", "quake", "rocks", "volcano", "fire", "meteor",
                                                "blizzard", "flood", "drought", "hail", "sand")},
}
STREAM = {"disaster.tornado", "disaster.wind", "disaster.rain", "disaster.earthquake", "disaster.fire", "disaster.blizzard", "disaster.sandstorm",
          "disaster.tsunami", "disaster.flood", "disaster.drought", "alert.siren"}

def main(skip_sounds=False):
    atlas = Image.new("RGBA", (TEX, TEX), (0, 0, 0, 0))
    packer = textures.Packer(TEX)
    cubes = build_device(atlas, packer) + arm_cubes()
    skin = textures.steve_skin()
    os.makedirs(BB_DIR, exist_ok=True)
    with open(os.path.join(BB_DIR, "disaster_remote.bbmodel"), "w") as f: json.dump(export_bbmodel(cubes, atlas, skin), f)
    geo, anim = export_geo(cubes), export_anims()
    write_json(os.path.join(BB_DIR, "disaster_remote.geo.json"), geo)
    write_json(os.path.join(BB_DIR, "disaster_remote.animation.json"), anim)
    write_json(os.path.join(ASSETS, "geo/disaster_remote.geo.json"), geo)
    write_json(os.path.join(ASSETS, "animations/disaster_remote.animation.json"), anim)
    atlas.save(os.path.join(BB_DIR, "disaster_remote.png"))
    save(atlas, "item/disaster_remote.png")
    save(textures.icon_sheet(), "gui/disaster_icons.png")
    save(textures.gui_panel(), "gui/scanlines.png")
    save(textures.vignette(), "misc/vignette.png")
    save(textures.funnel_texture(), "environment/funnel.png")
    save(textures.cloud_texture(5, True), "environment/storm_cloud.png")
    save(textures.spiral_texture(), "environment/hurricane.png")
    save(textures.foam_texture(), "environment/wave_foam.png")
    save(textures.smoke_column_texture(), "environment/ash_column.png")
    save(Image.new("RGBA", (4, 4), (255, 255, 255, 255)), "misc/white.png")
    for k in ("rain", "hail", "snow", "sand"): save(textures.streak_texture(k, seed=len(k) * 7), f"environment/curtain_{k}.png")
    save(textures.dust_wall_texture(), "environment/dust_wall.png")
    save(textures.mud_water_texture(), "environment/mud_water.png")
    save(textures.glow_texture(), "environment/glow.png")
    save(textures.streak_ribbon_texture(), "environment/streak.png")
    for k, im in textures.flame_frames().items(): save(im, f"particle/{k}.png")
    save(textures.soft_sprite_sheet(), "environment/soft_particles.png")
    env = os.path.join(ASSETS, "textures/environment")
    for f in os.listdir(env):  # smooth (linear) sampling for the soft volumetric textures
        if f.endswith(".png"): write_json(os.path.join(env, f + ".mcmeta"), {"texture": {"blur": True, "clamp": False}})
    for k, im in textures.particle_textures().items(): save(im, f"particle/{k}.png")
    icon = textures.mod_icon(); icon.save(os.path.join(ASSETS, "icon.png"))
    for name, texs in PARTICLES.items():
        write_json(os.path.join(ASSETS, f"particles/{name}.json"), {"textures": [f"natural_disasters:{t}" for t in texs]})
    write_json(os.path.join(ASSETS, "models/item/disaster_remote.json"), {
        "parent": "builtin/entity", "textures": {"particle": "natural_disasters:item/disaster_remote"},
        "gui_light": "front",
        "display": {
            "gui": {"rotation": [20, -30, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
            "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
            "thirdperson_righthand": {"rotation": [70, 0, 0], "translation": [0, 1.5, -1.5], "scale": [0.55, 0.55, 0.55]},
            "thirdperson_lefthand": {"rotation": [70, 0, 0], "translation": [0, 1.5, -1.5], "scale": [0.55, 0.55, 0.55]},
            "firstperson_righthand": {"rotation": [0, -20, 0], "translation": [2, 2, 0], "scale": [0.6, 0.6, 0.6]},
            "firstperson_lefthand": {"rotation": [0, 20, 0], "translation": [2, 2, 0], "scale": [0.6, 0.6, 0.6]},
            "head": {"rotation": [0, 180, 0], "translation": [0, 10, -4], "scale": [0.8, 0.8, 0.8]}}})
    write_json(os.path.join(ASSETS, "sounds.json"), {k: {"sounds": [{"name": f"natural_disasters:{s}", "stream": k in STREAM} for s in v],
                                                          "subtitle": f"subtitles.natural_disasters.{k}"} for k, v in SOUND_EVENTS.items()})
    if not skip_sounds: sounds.generate(os.path.join(ASSETS, "sounds"), only=[a[7:] for a in sys.argv if a.startswith("--only=")] or None)
    print("assets generated:", len(cubes), "cubes")

if __name__ == "__main__":
    main(skip_sounds="--no-sounds" in sys.argv)
