/**
 * Client-side rendering. Near cubes: {@link io.github.pirut.chunks3.client.ClientCubeWorld},
 * {@link io.github.pirut.chunks3.client.CubeMesher} and {@link io.github.pirut.chunks3.client.CubeRenderer},
 * drawn with vanilla's terrain shaders. Far terrain: {@link io.github.pirut.chunks3.client.FarRenderer}
 * asks for columns and draws them, {@link io.github.pirut.chunks3.client.FarMesher} turns them into
 * 16-byte faces, {@link io.github.pirut.chunks3.client.FarGpu} keeps those faces on the GPU and
 * {@link io.github.pirut.chunks3.client.FarShaders} holds its GLSL.
 *
 * <p>Under an Iris shader pack far terrain is left out ({@link io.github.pirut.chunks3.client.FarPack}).
 * Drawing it through the pack's Voxy code is unfinished, behind {@code -Dchunks3.far.packVoxy=true}.
 */
package io.github.pirut.chunks3.client;
