package io.github.pirut.chunks3.client;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * GLSL for far terrain. The vertex shader unpacks {@link FarGpu} faces straight from a buffer
 * texture by vertex number, six vertices a face, so faces cost 16 bytes rather than four full
 * vertices. The fragment shader textures, shades, lights and fogs them like vanilla terrain.
 */
final class FarShaders {
    private FarShaders() {}

    /**
     * Defines for a far terrain program by fade ({@link FarGpu#NO_FADE}, {@link FarGpu#FADE_OUT},
     * {@link FarGpu#FADE_IN}). Where a level gives way to the next coarser one, both are drawn over
     * the coarser level's ring of columns at the edge, and a dither hands each pixel to one of them:
     * the finer level thins out across the ring as the coarser one fills in, so the step in voxel
     * size, height and texture between them blends over a column's width instead of showing as a
     * seam. Only those few columns are drawn twice, and only their programs discard fragments.
     */
    static String fade(int fade) {
        return fade == 0 ? "" : "#define EARTH_FADE " + fade + "\n";
    }

    /**
     * How long a finer level takes to fade in over the coarser one when its columns arrive, in
     * hundredths of a second, when the camera is slow; faster, {@link FarFade} draws it out.
     */
    static final int FADE_TICKS = 60;

    /**
     * The define for a program that draws far terrain only where the game drew none of its own
     * blocks, from a copy of the game's depth before any far terrain ({@link FarBlockDepth}). While
     * the ground near the player settles, far columns inside the blocks' reach are drawn with it:
     * coarse voxels standing in under the player for finer columns still on their way, and voxels
     * not cut away yet where cubes have come since their mesh, otherwise covered the blocks there.
     */
    static final String GROUND = "#define EARTH_GROUND\n";

    /** Blocks of height over which the haze thins to about a third (1/e): roughly how deep the hazy lower air is. */
    private static final float HAZE_HEIGHT = 1000.0F;

    static final String VERTEX = String.format(java.util.Locale.ROOT,
            "const float earth_HazeHeight = %.1f;\nconst float earth_Edge = %.1f;\n", HAZE_HEIGHT, 0.95F * io.github.pirut.chunks3.far.Far.reach()) + """
            uniform usamplerBuffer earth_Quads;
            uniform isamplerBuffer earth_Columns;
            uniform mat4 earth_ModelView;
            uniform mat4 earth_Projection;
            uniform ivec3 earth_CameraBlock;
            uniform vec3 earth_CameraFraction;
            uniform int earth_FogShape;

            out vec2 earth_tile;
            out float earth_distance;
            out float earth_edge;
            flat out uint earth_face;
            flat out uint earth_light;
            flat out uint earth_look;
            flat out uint earth_normal;
            out vec3 earth_position;
            flat out vec3 earth_anchor;
            flat out float earth_reach;
            #ifdef EARTH_FADE
            uniform uint earth_Now;
            // Each level's fade length in hundredths of a second, by the coarser level's number (see FarFade).
            uniform float earth_FadeTicks[10];
            out vec2 earth_band;
            flat out float earth_arrived;
            flat out float earth_merging;
            #endif
            out vec3 earth_vcolour;
            out vec3 earth_vnormal;
            flat out float earth_smooth;
            out vec3 earth_where;
            out vec2 earth_cellAt;
            flat out int earth_grid;

            // How far a face reaches past its edges, per block of distance: just under half a pixel (see FarGpu#grow).
            uniform float earth_Grow;

            // Corners (along the face's width, along its height) per direction, counter-clockwise from outside.
            const ivec2 CORNERS[24] = ivec2[](
                ivec2(0, 0), ivec2(1, 0), ivec2(1, 1), ivec2(0, 1),
                ivec2(0, 0), ivec2(0, 1), ivec2(1, 1), ivec2(1, 0),
                ivec2(0, 0), ivec2(0, 1), ivec2(1, 1), ivec2(1, 0),
                ivec2(0, 0), ivec2(1, 0), ivec2(1, 1), ivec2(0, 1),
                ivec2(0, 0), ivec2(1, 0), ivec2(1, 1), ivec2(0, 1),
                ivec2(0, 0), ivec2(0, 1), ivec2(1, 1), ivec2(1, 0));
            const int TRIANGLES[6] = int[](0, 1, 2, 0, 2, 3);

            // A point on a face, given as fractions along its width and its height.
            vec3 earth_local(uint face, vec2 ab, float x, float y, float z, float width, uint extent, float v) {
                if (face < 2u) return vec3((x + ab.x * width) * v, y, (z + ab.y * float(extent + 1u)) * v);
                if (face < 4u) return vec3((x + ab.x * width) * v, y + ab.y * float(extent) / 16.0, z * v);
                return vec3(x * v, y + ab.y * float(extent) / 16.0, (z + ab.x * width) * v);
            }

            // Where smooth ground's grid point g lies across its column, in voxels: the edges, then the middle of each voxel column.
            float earth_place(float g) {
                return clamp(g - 0.5, 0.0, 16.0);
            }

            vec3 earth_decodeNormal(uint code) {
                vec2 xz = (vec2(float(code & 63u), float(code >> 6)) - 32.0) / 31.0;
                return vec3(xz.x, sqrt(max(0.0, 1.0 - dot(xz, xz))), xz.y);
            }

            vec3 earth_rgb(uint colour) {
                return vec3(float((colour >> 16) & 255u), float((colour >> 8) & 255u), float(colour & 255u)) / 255.0;
            }

            void main() {
            #ifdef EARTH_INDEXED
                // Drawn by index: four corners a face, 0 1 2 0 2 3 picked by the indices.
                int quadIndex = gl_VertexID >> 2;
                int corner = gl_VertexID & 3;
            #else
                int quadIndex = gl_VertexID / 6;
                int corner = TRIANGLES[gl_VertexID - quadIndex * 6];
            #endif
                uvec4 q = texelFetch(earth_Quads, quadIndex);
                uint face = (q.x >> 10) & 7u;
                float width = float(((q.x >> 13) & 15u) + 1u);
                ivec4 column = texelFetch(earth_Columns, int((q.x >> 25) | ((q.z >> 20) << 7)));
                // The slot's fourth int holds the level, and above it when the column last began to fade (see FarGpu#stamp).
                int level = column.w & 15;
                float v = float(1 << level);
                float x = float(q.x & 31u), z = float((q.x >> 5) & 31u), y = float(int(q.y)) / 16.0;
                uint extent = q.z & 0xFFFFFu;
                vec3 origin = vec3(column.xyz - earth_CameraBlock) - earth_CameraFraction;
                vec3 local, middle = vec3(0.0);
                bool slim = face < 6u && ((q.w >> 20) & 63u) == 0u && (q.w >> 26) != 0u;
                earth_smooth = 0.0;
                earth_vcolour = vec3(1.0);
                earth_vnormal = vec3(0.0, 1.0, 0.0);
                earth_cellAt = vec2(0.0);
                earth_grid = 0;
                if (face >= 6u) {
                    // Smooth ground: each corner is a grid point of the column, whose height, colour and slope follow the faces.
                    uint side = q.w >> 20;
                    uint shown = face == 6u ? 1u : 2u + side;
                    vec2 ab = vec2(CORNERS[int(shown) * 4 + corner]);
                    float gx = x, gz = z;
                    if (face == 6u) { gx += ab.x * width; gz += ab.y * float(extent + 1u); }
                    else if (side < 2u) gx += ab.x * width;
                    else gz += ab.x * width;
                    uvec4 point = texelFetch(earth_Quads, int(q.y) + int(gz) * 18 + int(gx));
                    float height = float(int(point.x)) / 256.0;
                    if (face == 7u && ab.y < 0.5) height -= float(extent) / 16.0;
                    local = vec3(earth_place(gx) * v, height, earth_place(gz) * v);
                    earth_cellAt = vec2(earth_place(gx), earth_place(gz));
                    earth_grid = int(q.y);
                    earth_smooth = 1.0;
                    earth_vcolour = earth_rgb(point.y);
                    earth_vnormal = face == 6u ? earth_decodeNormal(point.z)
                            : vec3(side == 2u ? -1.0 : side == 3u ? 1.0 : 0.0, 0.0, side == 0u ? -1.0 : side == 1u ? 1.0 : 0.0);
                    face = shown;
                } else if (slim) {
                    // Too thin for voxels (see Slim): at its true width, and never under a pixel.
                    vec3 at = vec3((vec2(x, z) * 4.0 + vec2(float((q.x >> 13) & 3u), float((q.x >> 15) & 3u)) + 0.5) * v / 8.0, y).xzy;
                    float pixel = earth_Grow * length(origin + at);
                    uint code = q.w >> 26;
                    if (code == 63u) {
                        float yaw = float(extent & 63u) * 6.2831853 / 64.0, turn = float((extent >> 6) & 127u) * 6.2831853 / 128.0;
                        vec3 level = vec3(-sin(yaw), 0.0, cos(yaw)), up = vec3(0.0, 1.0, 0.0);
                        // Root, root, tip, tip; narrower towards the tip.
                        bool tip = corner >= 2;
                        float across = max(tip ? 0.7 : 1.7, pixel) * (corner == 1 || corner == 2 ? 1.0 : -1.0);
                        local = at + (tip ? float(extent >> 13) : 0.0) * (cos(turn) * level + sin(turn) * up) + across * (cos(turn) * up - sin(turn) * level);
                    } else {
                        float thick = max(float(code) / 8.0, pixel);
                        vec2 ab = vec2(CORNERS[int(face) * 4 + corner]);
                        float side = (ab.x * 2.0 - 1.0) * thick, out_ = (face & 1u) == 1u ? thick : -thick;
                        local = at + vec3(face < 4u ? side : out_, ab.y * float(extent) / 16.0, face < 4u ? out_ : side);
                    }
                    middle = at;
                } else {
                    vec2 ab = vec2(CORNERS[int(face) * 4 + corner]);
                    local = earth_local(face, ab, x, y, z, width, extent, v);
                    // Faces merged to different lengths meet mid-edge, where rounding leaves pinholes
                    // that show the sky through the ground; each face reaches about half a pixel
                    // past its edges, which closes them.
                    vec2 grow = (ab * 2.0 - 1.0) * (earth_Grow * length(origin + local));
                    if (face < 2u) local.xz += grow;
                    else if (face < 4u) local.xy += grow;
                    else local.zy += grow;
                }
                vec3 position = origin + local;
                earth_position = position;
                earth_where = local;
                earth_anchor = earth_smooth > 0.5 ? position : slim ? origin + middle : origin + earth_local(face, vec2(0.5), x, y, z, width, extent, v);
                earth_reach = 16.0 * v;
            #ifdef EARTH_FADE
                // Where this point is among the coarser level's columns, from the middle of the one under the
                // camera, in column widths: that level's middle, which the finer level draws, ends at ±(hole + 1/2).
                int shift = level + (EARTH_FADE == 1 ? 5 : 4);
                ivec2 inColumn = earth_CameraBlock.xz - ((earth_CameraBlock.xz >> shift) << shift);
                earth_band = (position.xz + vec2(inColumn) + earth_CameraFraction.xz) / float(1 << shift) - 0.5;
                // How far a finer level that has just arrived is through taking over from the coarser one.
                // Where the camera has moved off, a merge runs it the other way, the coarser level taking back over.
                uint stamp = (uint(column.w) >> 4) & 0x7FFFFFFu;
                float since = clamp(float((earth_Now - stamp) & 0x7FFFFFFu) / earth_FadeTicks[shift - 4], 0.0, 1.0);
                earth_merging = stamp != 0u && (uint(column.w) & 0x80000000u) != 0u ? 1.0 : 0.0;
                earth_arrived = stamp == 0u ? 1.0 : earth_merging > 0.5 ? 1.0 - since : since;
            #endif
                gl_Position = earth_Projection * earth_ModelView * vec4(position, 1.0);
                earth_distance = earth_FogShape == 0 ? length(position) : max(length(position.xz), abs(position.y));
                // Haze thins with height, so a line of sight rising to a far summit crosses less of it
                // than one over the lowlands: distant ranges stand clear of the haze that hides the plains.
                float rise = position.y / earth_HazeHeight;
                if (rise > 0.01) earth_distance *= (1.0 - exp(-rise)) / rise;
                // Whatever rises clear still fades out before the coarsest level's square ends.
                earth_edge = smoothstep(0.8 * earth_Edge, earth_Edge, length(position.xz));

                // Textures repeat once per block, laid on each face as the block renderer lays them.
                if (face < 2u) earth_tile = local.xz;
                else if (face == 2u) earth_tile = vec2(-local.x, -local.y);
                else if (face == 3u) earth_tile = vec2(local.x, -local.y);
                else if (face == 4u) earth_tile = vec2(local.z, -local.y);
                else earth_tile = vec2(-local.z, -local.y);
                // Further out a texture spans more blocks, two to a voxel side, so each voxel reads as a
                // block of its own at any distance instead of a blur of tiny repeats.
                earth_tile /= max(1.0, v * 0.5);

                uint look = q.w & 0xFFFFFu;
                earth_normal = earth_smooth > 0.5 || slim ? 0u : q.w >> 20;
                earth_face = face;
                earth_light = (q.x >> 17) & 255u;
                earth_look = look;
            #ifdef EARTH_JITTER
                gl_Position.xy += earth_taaOffset() * gl_Position.w;
            #endif
            }
            """;

    /** Smooth ground's blended colour and slope, declared once whichever part needs them first. */
    private static final String SMOOTH_IN = """
            #ifndef EARTH_SMOOTH_IN
            #define EARTH_SMOOTH_IN
            in vec3 earth_vcolour;
            in vec3 earth_vnormal;
            flat in float earth_smooth;
            in vec3 earth_where;
            in vec2 earth_cellAt;
            flat in int earth_grid;
            #endif
            """;

    /** Shared by both fragment shaders: the face's texel (or average colour), before tint. */
    private static final String SAMPLE = SMOOTH_IN + """
            #ifndef EARTH_TILE_IN
            #define EARTH_TILE_IN
            in vec2 earth_tile;
            #endif
            in float earth_distance;
            flat in uint earth_face;
            flat in uint earth_light;
            flat in uint earth_look;

            uniform sampler2D earth_Atlas;
            uniform usamplerBuffer earth_Quads;
            uniform usamplerBuffer earth_Looks;

            #ifdef EARTH_GROUND
            // The game's depth as its own blocks left it, before any far terrain (see FarBlockDepth).
            uniform sampler2D earth_Blocks;

            // Drops the fragment where the game drew one of its own blocks: far terrain inside their
            // reach only fills in for blocks still loading, never covers the ones already there.
            void earth_ground() {
                // Depth is reversed: cleared to 0 where nothing drew.
                if (texelFetch(earth_Blocks, ivec2(gl_FragCoord.xy), 0).r > 0.0) discard;
            }
            #endif

            // The face's look (see FarLooks), read by each pixel shaded rather than by each of the
            // face's four corners and handed on: the shading pass after the depth pre-pass shades
            // only the pixels it keeps, but runs the vertex shader for every face.
            vec4 earth_sprite;
            vec3 earth_average;
            vec3 earth_tint;
            uint earth_blockId;
            uint earth_flags;

            vec3 earth_lookRgb(uint colour) {
                return vec3(float((colour >> 16) & 255u), float((colour >> 8) & 255u), float(colour & 255u)) / 255.0;
            }

            // Reads the face's look; done first by every main that shades.
            void earth_readLook() {
                uvec4 a = texelFetch(earth_Looks, int(earth_look) * 2);
                uvec4 b = texelFetch(earth_Looks, int(earth_look) * 2 + 1);
                earth_sprite = uintBitsToFloat(a);
                earth_average = earth_lookRgb(b.x);
                // Smooth ground's colours come tinted.
                earth_tint = earth_smooth > 0.5 ? vec3(1.0) : earth_lookRgb(b.y);
                earth_blockId = b.z;
                earth_flags = b.w;
            }

            // The texture this pixel shows: the face's own, or on textured smooth ground the block of
            // the voxel column under the pixel, laid from above on gentle slopes and from the side on steep ones.
            bool earth_looked = false;
            vec4 earth_hereSprite;
            vec2 earth_hereTile;
            vec3 earth_hereAverage;

            void earth_here() {
                if (earth_looked) return;
                earth_looked = true;
                earth_hereSprite = earth_sprite;
                earth_hereTile = earth_tile;
                earth_hereAverage = earth_average;
                if (earth_smooth < 0.5 || (earth_flags & 1u) == 0u) return;
                ivec2 cell = clamp(ivec2(floor(earth_cellAt)), ivec2(0), ivec2(15));
                uint id = texelFetch(earth_Quads, earth_grid + (cell.y + 1) * 18 + cell.x + 1).w;
                if (id != 0u) {
                    earth_hereSprite = uintBitsToFloat(texelFetch(earth_Looks, int(id - 1u) * 2));
                    uint average = texelFetch(earth_Looks, int(id - 1u) * 2 + 1).x;
                    earth_hereAverage = vec3(float((average >> 16) & 255u), float((average >> 8) & 255u), float(average & 255u)) / 255.0;
                }
                vec3 n = earth_vnormal;
                vec3 w = earth_where;
                if (n.y * n.y > 0.5 * dot(n, n)) earth_hereTile = w.xz;
                else if (abs(n.z) >= abs(n.x)) earth_hereTile = vec2(n.z > 0.0 ? w.x : -w.x, -w.y);
                else earth_hereTile = vec2(n.x > 0.0 ? -w.z : w.z, -w.y);
            }

            vec2 earth_atlasUv() {
                earth_here();
                return earth_hereSprite.xy + fract(earth_hereTile) * (earth_hereSprite.zw - earth_hereSprite.xy);
            }

            vec4 earth_sample() {
                if (earth_smooth > 0.5 && (earth_flags & 1u) == 0u) return vec4(earth_vcolour, 1.0);
                if ((earth_flags & 1u) == 0u) return vec4(earth_average, 1.0);
                earth_here();
                vec2 size = earth_hereSprite.zw - earth_hereSprite.xy;
                vec4 texel = textureGrad(earth_Atlas, earth_atlasUv(), dFdx(earth_hereTile) * size, dFdy(earth_hereTile) * size);
                // Smooth ground's colour blends from voxel column to voxel column; the texture keeps its pattern on top.
                if (earth_smooth > 0.5) return vec4(earth_vcolour * min(texel.rgb / max(earth_hereAverage, vec3(1.0 / 255.0)), vec3(3.0)), 1.0);
                return vec4(texel.rgb, 1.0);
            }

            vec2 earth_levels() {
                return vec2(float(earth_light >> 4), float(earth_light & 15u));
            }

            #ifdef EARTH_FADE
            in vec2 earth_band;
            flat in float earth_arrived;
            flat in float earth_merging;
            uniform float earth_FadeHole;

            // Drops the fragment where the other level has this pixel: across the coarser level's outer
            // ring of middle columns the finer level's share falls from all to none, by a dither both share.
            // Where a finer level has only just arrived, its share also grows from none to all over a moment,
            // and where the camera has moved off, it shrinks back to none.
            void earth_fade() {
                float coarse = smoothstep(earth_FadeHole - 0.5, earth_FadeHole + 0.5, max(abs(earth_band.x), abs(earth_band.y)));
                // A merge happens just outside the ring, where the coarser level has it all: there only the time counts.
                coarse = earth_merging > 0.5 ? 1.0 - earth_arrived : max(coarse, 1.0 - earth_arrived);
                vec2 pixel = gl_FragCoord.xy;
                float dither = fract(52.9829189 * fract(dot(pixel, vec2(0.06711056, 0.00583715))));
                if (EARTH_FADE == 1 ? dither < coarse : dither >= coarse) discard;
            }
            #endif
            """;

    /**
     * The ground slope a far face stands for, from {@link FarMesher#normalCode}; a zero vector for
     * faces that keep their own normal (foliage and undersides).
     */
    private static final String SLOPE = SMOOTH_IN + """
            flat in uint earth_normal;
            #ifndef EARTH_TILE_IN
            #define EARTH_TILE_IN
            in vec2 earth_tile;
            #endif

            // How far a face is lit as its ground's slope rather than as its own face. Where a voxel
            // spans plenty of pixels it is lit face by face, as a block is, with a lit top and shaded
            // sides. Smaller, a stepped hillside lit that way breaks into stripes of lit treads and
            // dark risers, so there the slope takes most of it over and the steps keep only a
            // light relief. A texture spans half a voxel.
            float earth_faceShare() {
                float pixels = 2.0 / max(length(fwidth(earth_tile)), 1e-5);
                return smoothstep(2.0, 10.0, pixels);
            }

            float earth_slopeShare() {
                return 0.85 * (1.0 - earth_faceShare());
            }

            vec3 earth_slope() {
                if (earth_smooth > 0.5) return normalize(earth_vnormal);
                if (earth_normal == 0u) return vec3(0.0);
                vec2 xz = (vec2(float(earth_normal & 63u), float(earth_normal >> 6)) - 32.0) / 31.0;
                return vec3(xz.x, sqrt(max(0.0, 1.0 - dot(xz, xz))), xz.y);
            }
            """;

    /**
     * Vanilla's side shading (up, north and south, east and west), weighted by how far the face's
     * ground slope leans each way, so a stepped hillside shades as one slope instead of stripes.
     */
    private static final String SHADE = SLOPE + """
            uniform float earth_Shade[6];

            float earth_shade() {
                vec3 slope = earth_slope();
                if (slope == vec3(0.0)) return earth_Shade[earth_face];
                vec3 weight = slope * slope;
                // Near by, smooth lighting darkens every stair corner of a stepped slope; flat ground
                // and sheer walls have none, so the far slope darkens most at 45 degrees to match.
                float corners = 1.0 - 0.9 * slope.y * (1.0 - slope.y);
                float even = (weight.x * earth_Shade[4] + weight.y * earth_Shade[1] + weight.z * earth_Shade[2]) * corners;
                return mix(earth_Shade[earth_face], even, earth_slopeShare());
            }
            """;

    /** Vanilla look: lightmap, side shading and linear fog, as terrain.fsh does. */
    static final String FRAGMENT = SAMPLE + SHADE + """
            uniform sampler2D earth_Lightmap;
            uniform vec4 earth_ColorModulator;
            uniform float earth_FogStart;
            uniform float earth_FogEnd;
            uniform vec4 earth_FogColor;
            in float earth_edge;

            out vec4 earth_fragColor;

            void main() {
            #ifdef EARTH_FADE
                earth_fade();
            #endif
            #ifdef EARTH_GROUND
                earth_ground();
            #endif
                earth_readLook();
                vec4 colour = earth_sample();
                colour.rgb *= earth_tint * earth_shade();
                // As sample_lightmap.glsl does, from light levels rather than 16ths of them.
                vec2 light = clamp(earth_levels() / 16.0 + 0.5 / 16.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0));
                colour *= texture(earth_Lightmap, light) * earth_ColorModulator;
                float fog = earth_distance <= earth_FogStart ? 0.0
                        : earth_distance < earth_FogEnd ? (earth_distance - earth_FogStart) / (earth_FogEnd - earth_FogStart) : 1.0;
                fog = max(fog, earth_edge);
                if (fog > 0.0) colour.rgb = mix(colour.rgb, earth_FogColor.rgb, fog * earth_FogColor.a);
                earth_fragColor = vec4(colour.rgb, 1.0);
            }
            """;

    // Shader packs (see FarPack) ----------------------------------------------------------------

    /** What Voxy declares ahead of a pack's {@code voxy_opaque.glsl}. */
    private static final String VOXY_PARAMETERS = """
            struct VoxyFragmentParameters {
                vec4 sampledColour;
                vec2 tile;
                vec2 uv;
                uint face;
                uint modelId;
                vec2 lightMap;
                vec4 tinting;
                uint customId;
            };
            """;

    /**
     * Hands each fragment to the pack's Voxy code, which writes the pack's own targets. It must not discard outside
     * the fades: that would make the GPU shade every hidden face before testing its depth. What the game drew is
     * kept clear by the depth buffer instead (see {@link FarLod#beginDraw}).
     */
    private static final String PACK_MAIN = SAMPLE + """
            // Far terrain's depth for the pack to read, after the pack's own outputs (see FarLod#depthTexture).
            layout(location = EARTH_DEPTH_OUTPUT) out float earth_depth;

            void main() {
            #ifdef EARTH_FADE
                earth_fade();
            #endif
                earth_depth = earth_storedDepth(1.0 / gl_FragCoord.w);
                earth_readLook();
                vec4 colour = earth_sample();
                vec2 light = clamp(earth_levels() / 16.0 + 0.5 / 16.0, vec2(8.0 / 256.0), vec2(248.0 / 256.0));
                // Packs number their blocks from 10000 up; a block the pack doesn't list is a plain one.
                uint id = earth_blockId == 0u ? 10000u : earth_blockId;
                voxy_emitFragment(VoxyFragmentParameters(colour, floor(earth_tile), earth_atlasUv(), earth_face, earth_look, light,
                        vec4(earth_tint, 1.0), id));
            }
            """;

    /** The fragment shader for a pack's far terrain: its Voxy code between our declarations and main, #extension lines first. */
    static String packFragment(String header, String patch, int outputs) {
        header += "#define EARTH_DEPTH_OUTPUT " + outputs + "\n";
        int end = header.indexOf('\n') + 1;
        StringBuilder extensions = new StringBuilder(), body = new StringBuilder();
        for (String line : patch.split("\n", -1)) {
            String trimmed = line.trim();
            if (trimmed.startsWith("#extension")) extensions.append(trimmed).append('\n');
            else if (!trimmed.startsWith("#version")) body.append(line).append('\n');
        }
        return header.substring(0, end) + extensions + header.substring(end) + VOXY_PARAMETERS + FarLod.depthGlsl() + body + PACK_MAIN;
    }
}
