// How grass moves. The same function is in Illuminate (shaders/lib/vertex/grass_wind.glsl); keep the two alike.
// Everything comes from Wind.java, which reads the Living Wind mod.
//   lie:  xy where the camera is in the gust pattern (the pattern drifts downwind), zw wind direction times strength
//   gust: x gust strength, y seconds, z 1 while there is wind data, w unused
//   place: xy where the camera is on the ground, wrapped, for each tuft's own rhythm, z how many prints there are, w 1 if grass parts around creatures

float elysium_hash(vec2 cell) {
    uvec2 c = uvec2(ivec2(mod(cell, 256.0)));
    uint h = c.x * 0x9E3779B1u ^ c.y * 0x85EBCA77u;
    h = (h ^ (h >> 15u)) * 0x2C1B3C6Du;
    h ^= h >> 13u;
    return float(h & 0xFFFFu) / 65535.0;
}

float elysium_noise(vec2 p) {
    vec2 c = floor(p), f = p - c;
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(elysium_hash(c), elysium_hash(c + vec2(1.0, 0.0)), f.x),
               mix(elysium_hash(c + vec2(0.0, 1.0)), elysium_hash(c + vec2(1.0, 1.0)), f.x), f.y);
}

// scene: position from the camera. height: blocks above the plant's root.
// xyz: how far the vertex moves. w: 0 to 1, how hard a gust presses here.
vec4 elysium_sway(vec3 scene, float height, vec4 lie, vec4 gust, vec4 place) {
    float strength = length(lie.zw);
    vec2 along = strength > 0.001 ? lie.zw / strength : vec2(1.0, 0.0);
    // waves of gusts, 32 and 12 blocks apart, travelling with the pattern
    vec2 field = scene.xz + lie.xy;
    float wave = smoothstep(0.38, 0.72, 0.65 * elysium_noise(field / 32.0) + 0.35 * elysium_noise(field / 12.0));
    // Living Wind runs from 0.05 on a calm day to 1.6 in a storm; light wind already moves grass
    float force = 1.15 * strength / (strength + 0.55);
    float press = min(1.0, force * (0.15 + (0.70 + 0.30 * min(gust.x, 1.0)) * wave));
    // each tuft trembles in its own time, more inside a gust
    vec2 own = scene.xz + place.xy;
    float beat = dot(own, vec2(1.3, 1.9));
    float shiver = sin(gust.y * 3.1 + beat) + 0.6 * sin(gust.y * 5.3 + 1.7 * beat);
    float bend = height * (0.45 + 0.35 * height);
    vec2 push = along * (0.75 * press + 0.04 * shiver * (0.25 + press))
              + vec2(-along.y, along.x) * 0.05 * shiver * (0.2 + press);
    push *= bend;
    // a bent blade is no longer than an upright one
    return vec4(push.x, -0.45 * dot(push, push) / max(height, 0.3), push.y, press);
}

// Grass parts around creatures (Tread.java). prints: four of them, a column each: xyz from the camera, w the radius in
// whole 32nds of a block with the strength as its fraction. sum: xy the push so far, z the hardest press.
void elysium_tread(inout vec4 sum, vec3 root, mat4 prints) {
    for (int i = 0; i < 4; i++) {
        vec4 print = prints[i];
        float radius = max(floor(print.w) / 32.0, 0.1);
        vec2 away = root.xz - print.xz;
        float far = length(away);
        // not for one that flies over, or stands on a ledge above
        float press = fract(print.w) * (1.0 - smoothstep(0.4 * radius, 1.3 * radius, far))
                    * (1.0 - smoothstep(0.7, 1.6, abs(root.y - print.y)));
        sum.xy += away / max(far, 0.05) * press;
        sum.z = max(sum.z, press);
    }
}

// How far a vertex moves in all: laid over away from the creature, and swaying less while it is held down.
vec3 elysium_parted(vec3 sway, float height, vec4 sum) {
    float push = length(sum.xy), lean = 1.15 * min(push, 1.0);
    vec2 way = sum.xy / max(push, 0.001);
    float over = min(height, 1.2);
    vec3 laid = vec3(way.x * sin(lean) * over, (cos(lean) - 1.0) * height - 0.15 * sum.z * height, way.y * sin(lean) * over);
    return sway * (1.0 - 0.8 * sum.z) + laid;
}
