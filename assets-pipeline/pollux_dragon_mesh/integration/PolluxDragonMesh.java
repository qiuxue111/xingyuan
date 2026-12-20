package com.castoricescythe.client.renderer;

import com.castoricescythe.CastoriceScytheMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/** Client-only. The entity renderer is rebuilt on resource reload, so it owns the mesh cache. */
final class PolluxDragonMesh {
    static final ResourceLocation BODY = texture("body_spectral");
    private static final ResourceLocation WING = texture("wing_spectral");
    private static final ResourceLocation BODY_GLOW = texture("body_glow");
    private static final ResourceLocation WING_GLOW = texture("wing_glow");
    private static final float EPS = 1e-6F;
    private static final Pattern SPACE = Pattern.compile("\\s+");

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(CastoriceScytheMod.MOD_ID,
                "textures/entity/pollux_dragon/pollux_" + name + ".png");
    }

    private enum Joint {
        BODY("body", 0, 0, 0, 0),
        JAW("jaw", 0, 1.577F, 1.027F, .16F),
        LEFT("wing_l", .167F, .418F, .407F, .72F),
        RIGHT("wing_r", -.167F, .418F, .407F, .72F),
        TAIL("tail", 0, -.008F, -1.590F, .50F);

        final String name;
        final Vector3f pivot;
        final float radius;

        Joint(String name, float x, float y, float z, float radius) {
            this.name = name;
            this.pivot = new Vector3f(x, y, z);
            this.radius = radius;
        }
    }

    private static final class Vertex {
        final Vector3f rest, normal;
        final Vector2f uv;
        final Vector3f p = new Vector3f(), n = new Vector3f();
        float weight = 1;

        Vertex(Vector3f rest, Vector3f normal, Vector2f uv) {
            this.rest = rest;
            this.normal = normal;
            this.uv = uv;
        }

        void emit(VertexConsumer out, int argb, int light) {
            out.addVertex(p.x, p.y, p.z, argb, uv.x, uv.y, OverlayTexture.NO_OVERLAY, light, n.x, n.y, n.z);
        }
    }

    private record Mesh(Joint joint, Vertex[] vertices, Vertex[] skin, Vertex[] wings) {
        // Transform each indexed vertex once, sharing positions and normals between the two passes.
        void pose(PoseStack.Pose pose, Quaternionf rotation) {
            for (Vertex v : vertices) {
                v.p.set(v.rest);
                v.n.set(v.normal);
                if (rotation != null && v.weight > 0) {
                    v.p.sub(joint.pivot).rotate(rotation).add(joint.pivot);
                    v.n.rotate(rotation);
                    if (v.weight < 1) {
                        v.p.lerp(v.rest, 1 - v.weight);
                        v.n.lerp(v.normal, 1 - v.weight).normalize();
                    }
                }
                pose.pose().transformPosition(v.p);
                pose.transformNormal(v.n, v.n);
            }
        }
    }

    private final Mesh[] parts = new Mesh[Joint.values().length];

    PolluxDragonMesh(ResourceManager resources) {
        for (Joint joint : Joint.values()) {
            var file = ResourceLocation.fromNamespaceAndPath(CastoriceScytheMod.MOD_ID,
                    "models/entity/pollux_dragon/pollux_" + joint.name + ".obj");
            try (var input = resources.openAsReader(file)) {
                parts[joint.ordinal()] = read(input, joint);
            } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException e) {
                throw new IllegalStateException("Cannot read " + file, e);
            }
        }
        Vertex[] sorted = parts[Joint.BODY.ordinal()].vertices.clone();
        Arrays.sort(sorted, Comparator.comparingDouble(v -> v.rest.x));
        for (Mesh part : parts) {
            if (part.joint != Joint.BODY) bindSeam(part, sorted);
        }
    }

    // The export uses matching positive v/vt/vn indices. Keep UV and normal splits intact.
    private static Mesh read(BufferedReader input, Joint joint) throws IOException {
        var positions = new ArrayList<Vector3f>();
        var normals = new ArrayList<Vector3f>();
        var coords = new ArrayList<Vector2f>();
        var skin = new ArrayList<Vertex>();
        var wings = new ArrayList<Vertex>();
        List<Vertex> group = null;
        Vertex[] vertices = null;
        for (String line; (line = input.readLine()) != null; ) {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] t = SPACE.split(line);
            switch (t[0]) {
                case "v" -> positions.add(xyz(t).add(joint.pivot));
                case "vn" -> normals.add(xyz(t).normalize());
                case "vt" -> coords.add(new Vector2f(Float.parseFloat(t[1]), 1 - Float.parseFloat(t[2])));
                case "usemtl" -> group = switch (t[1]) {
                    case "body", "eyes" -> skin;
                    case "wings" -> wings;
                    default -> throw new IOException("Unknown material: " + t[1]);
                };
                case "f" -> {
                    if (t.length != 4 || group == null) throw new IOException("Expected a material and triangle: " + line);
                    if (vertices == null) {
                        vertices = new Vertex[positions.size()];
                        for (int i = 0; i < vertices.length; i++)
                            vertices[i] = new Vertex(positions.get(i), normals.get(i), coords.get(i));
                    }
                    for (int k = 1; k <= 3; k++) {
                        String[] ref = t[k].split("/");
                        if (ref.length != 3 || !ref[0].equals(ref[1]) || !ref[0].equals(ref[2]))
                            throw new IOException("Expected matching v/vt/vn indices: " + line);
                        group.add(vertices[Integer.parseInt(ref[0]) - 1]);
                    }
                }
            }
        }
        if (vertices == null || vertices.length != positions.size()) throw new IOException("Expected vertex arrays before faces");
        return new Mesh(joint, vertices, skin.toArray(Vertex[]::new), wings.toArray(Vertex[]::new));
    }

    private static Vector3f xyz(String[] t) {
        return new Vector3f(Float.parseFloat(t[1]), Float.parseFloat(t[2]), Float.parseFloat(t[3]));
    }

    // Snap coincident boundary points to the exact body floats. Blend in the hinge with smoothstep.
    private static void bindSeam(Mesh part, Vertex[] body) {
        var seam = new ArrayList<Vector3f>();
        for (Vertex v : part.vertices) {
            int lo = 0, hi = body.length;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (body[mid].rest.x < v.rest.x - EPS) lo = mid + 1;
                else hi = mid;
            }
            for (int i = lo; i < body.length && body[i].rest.x <= v.rest.x + EPS; i++) {
                if (body[i].rest.distanceSquared(v.rest) <= EPS * EPS) {
                    v.rest.set(body[i].rest);
                    v.weight = 0;
                    seam.add(v.rest);
                    break;
                }
            }
        }
        float radius = part.joint.radius;
        for (Vertex v : part.vertices) {
            if (v.weight == 0) continue;
            float dist2 = radius * radius;
            for (Vector3f shared : seam) dist2 = Math.min(dist2, shared.distanceSquared(v.rest));
            float t = Math.min(1, (float)Math.sqrt(dist2) / radius);
            v.weight = t * t * (3 - 2 * t);
        }
    }

    /** Called after the renderer has applied the dragon's translation, yaw, pitch and uniform scale. */
    void draw(PoseStack stack, MultiBufferSource buffers, int light, float age, float flap, float jaw, float alpha) {
        for (Mesh part : parts) {
            Quaternionf rotation = switch (part.joint) {
                case BODY -> null;
                case JAW -> Axis.XP.rotationDegrees(jaw);
                case LEFT -> Axis.ZP.rotationDegrees(flap);
                case RIGHT -> Axis.ZP.rotationDegrees(-flap);
                case TAIL -> Axis.YP.rotationDegrees(7 * Mth.sin(age * .13F))
                        .mul(Axis.XP.rotationDegrees(3 * Mth.cos(age * .09F)));
            };
            part.pose(stack.last(), rotation);
        }
        int fade = Math.round(Mth.clamp(alpha, 0, 1) * 255);
        int base = (fade << 24) | 0xFFFFFF;
        // eyes blends ONE + ONE, so fade RGB as well as alpha.
        int glow = fade * 0x01010101;
        pass(buffers.getBuffer(RenderType.entityTranslucent(BODY)), false, false, base, light);
        pass(buffers.getBuffer(RenderType.entityTranslucent(WING)), true, false, base, light);
        pass(buffers.getBuffer(RenderType.eyes(BODY_GLOW)), false, false, glow, LightTexture.FULL_BRIGHT);
        pass(buffers.getBuffer(RenderType.eyes(WING_GLOW)), true, true, glow, LightTexture.FULL_BRIGHT);
    }

    private void pass(VertexConsumer out, boolean wing, boolean doubleSided, int color, int light) {
        for (Mesh part : parts) {
            Vertex[] triangles = wing ? part.wings : part.skin;
            for (int i = 0; i < triangles.length; i += 3) {
                Vertex a = triangles[i], b = triangles[i + 1], c = triangles[i + 2];
                // NEW_ENTITY uses QUADS. The second triangle (A,C,C) is degenerate.
                a.emit(out, color, light);
                b.emit(out, color, light);
                c.emit(out, color, light);
                c.emit(out, color, light);
                if (doubleSided) {
                    // Only eyes culls back faces. Make thin PMX wing membranes glow on either side.
                    a.emit(out, color, light);
                    c.emit(out, color, light);
                    b.emit(out, color, light);
                    b.emit(out, color, light);
                }
            }
        }
    }

    // The server sets a 16-tick breath window. Ease into and out of the full hinge angle.
    static float jawDegrees(float ticksLeft) {
        float t = Mth.clamp(Math.min((16 - ticksLeft) / 3, ticksLeft / 4), 0, 1);
        return 22 * t * t * (3 - 2 * t);
    }

    /** Lip midpoint in the entity's local domain, independent of the camera and world translation. */
    static Vec3 breathOrigin(float x, float y, float z, float yaw, float pitch, float scale, float jaw) {
        Vector3f lower = new Vector3f(0, 1.43199146F, 1.45814826F);
        lower.sub(Joint.JAW.pivot).rotate(Axis.XP.rotationDegrees(jaw)).add(Joint.JAW.pivot);
        Vector3f middle = new Vector3f(0, 1.43557584F, 1.47584907F).lerp(lower, .5F);
        middle.mul(scale).rotate(Axis.XP.rotationDegrees(pitch)).rotate(Axis.YP.rotationDegrees(yaw)).add(x, y, z);
        return new Vec3(middle.x, middle.y, middle.z);
    }
}
