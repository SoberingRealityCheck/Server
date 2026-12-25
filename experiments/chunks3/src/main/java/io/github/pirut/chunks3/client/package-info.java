/**
 * Client-side rendering. Near cubes: {@link io.github.pirut.chunks3.client.ClientCubeWorld},
 * {@link io.github.pirut.chunks3.client.CubeMesher} and {@link io.github.pirut.chunks3.client.CubeRenderer},
 * drawn with vanilla's terrain shaders. Far terrain: {@link io.github.pirut.chunks3.client.FarRenderer}
 * asks for columns and draws them, {@link io.github.pirut.chunks3.client.FarMesher} turns them into
 * 16-byte faces, {@link io.github.pirut.chunks3.client.FarGpu} keeps those faces on the GPU and
 * {@link io.github.pirut.chunks3.client.FarShaders} holds its GLSL.
 *
 * <p>Shader packs are not supported in this port.
 */
package io.github.pirut.chunks3.client;
