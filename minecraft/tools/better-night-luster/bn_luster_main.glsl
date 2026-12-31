// Better Night (by SumYuzuGirl) sky, ported into Luster's deferred sky pass.
// Built by patch_luster.py from the player's own copies of both packs; not a
// redistribution of either. Shim: maps the vanilla core-shader names Better
// Night uses onto the uniforms Luster's deferred5 pass already declares.

// ---------- shim ----------
mat4  bn_mv;          // camera rotation (times sky rotation when BN_SKY_ROTATION is on)
float bn_game_time;   // vanilla GameTime: 0..1 every 24000 ticks (20 min)

#define ProjMat      gbufferProjection
#define ModelViewMat bn_mv
#define ScreenSize   (view_res * taau_render_scale)
#define GameTime     bn_game_time
#define playerPos    cameraPosition

// vanilla minecraft:matrix.glsl
mat2 mat2_rotate_z(float radians) {
    return mat2(cos(radians), -sin(radians), sin(radians), cos(radians));
}

//@BETTER_NIGHT_SOURCES@

// Iris celestial frame: Ry(-90) * Rz(sunPathRotation) * Rx(360 * angle), the
// same rotation Iris applies to the sun and moon. Built from the smooth
// sunAngle uniform, not shadowModelView, which Luster snaps every 2 degrees.
mat3 bn_celestial_rotation() {
    float a = tau * sunAngle;
    float s = radians(sunPathRotation);
    mat3 rx = mat3(1.0, 0.0, 0.0,  0.0, cos(a), sin(a),  0.0, -sin(a), cos(a));
    mat3 rz = mat3(cos(s), sin(s), 0.0,  -sin(s), cos(s), 0.0,  0.0, 0.0, 1.0);
    mat3 ry = mat3(0.0, 0.0, 1.0,  0.0, 1.0, 0.0,  -1.0, 0.0, 0.0); // -90 deg about Y: (x,y,z) -> (-z,y,x)
    return ry * rz * rx;
}

// Better Night's night layer (aurora, stars, constellations, labels, shooting
// stars) for one world-space view ray, in Better Night's display units.
// Mirrors the combine step of Better Night's core/sky.fsh, without the vanilla
// backdrop, fog colour and fake terrain, which Luster replaces.
vec3 bn_night_sky(vec3 world_dir) {
    bn_game_time = mod(frameTimeCounter, 1200.0) / 1200.0;

#ifdef BN_SKY_ROTATION
    mat3 rot = bn_celestial_rotation();
#else
    mat3 rot = mat3(1.0);
#endif
    vec3 star_dir = world_dir * rot;              // transpose(rot) * world_dir
    bn_mv = mat4(mat3(gbufferModelView) * rot);   // so screenPos(star_dir) lands on this pixel

    // horizon haze distances, as Better Night rebuilds them for its dome
    const float DISC_HEIGHT = 16.0;
    const float DISC_RADIUS = 512.0;
    float yc = max(world_dir.y, 0.0);
    float spherical_dist   = min(DISC_HEIGHT / max(yc, 1e-4), DISC_RADIUS);
    float cylindrical_dist = max(spherical_dist * sqrt(1.0 - yc * yc), DISC_HEIGHT) * HORIZON_HAZE;
    float fog_mask = 1.0 - pow(clamp(cylindrical_dist / 320.0, 0.0, 1.0), 1.3);

    // one screen pixel in radians (Better Night takes fwidth; this pass is a
    // fullscreen branch, so use the projection instead of derivatives)
    float pixel = 1.0 / pixelsPerRadian();

    float aurora_mask;
    vec3 aurora_col = aurora(world_dir, atan(world_dir.z, world_dir.x), aurora_mask);
    vec3 stars = starField(star_dir, pixel);

    vec3 sky = (aurora_col * mix(1.0, fog_mask, AURORA_HAZE) + stars * 0.5 * fog_mask) * 2.0;
    sky += shootingStars(star_dir, screenPos(star_dir)) * fog_mask;
    return max(sky, 0.0);
}

#undef ProjMat
#undef ModelViewMat
#undef ScreenSize
#undef GameTime
#undef playerPos
