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
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Client-only 165-bone Hierarchical Linear-Blend-Skinned (LBS) Spectral Dragon Pollux mesh & procedural animator.
 * Loads the 5 high-poly OBJ parts alongside the exact PMX-derived {@code pollux_skeleton.bin} skinning weights
 * so neck, head, jaw, tongue, forearms, 4-fingered claws, hind legs, multi-segment wings, feathers, and 9-segment
 * forked tail deform smoothly with zero seams.
 */
final class PolluxDragonMesh {
    static final ResourceLocation BODY = texture("body_spectral");
    private static final ResourceLocation WING = texture("wing_spectral");
    private static final ResourceLocation BODY_GLOW = texture("body_glow");
    private static final ResourceLocation WING_GLOW = texture("wing_glow");
    private static final ResourceLocation SKELETON_BIN = new ResourceLocation(
            CastoriceScytheMod.MOD_ID, "models/entity/pollux_dragon/pollux_skeleton.bin");

    private static final Pattern SPACE = Pattern.compile("\\s+");
    private static final float DEG_TO_RAD = (float) (Math.PI / 180.0);

    // Exact forward lip vertices in bind-pose MC coordinates (bones 36=upper_jaw, 25=lower_jaw)
    private static final float UPPER_LIP_X = 0.0F, UPPER_LIP_Y = 1.43557584F, UPPER_LIP_Z = 1.47584907F;
    private static final float LOWER_LIP_X = 0.0F, LOWER_LIP_Y = 1.43199146F, LOWER_LIP_Z = 1.45814826F;

    private static final int BONE_UPPER_JAW = 36;
    private static final int BONE_LOWER_JAW = 25;

    private static final int[] NECK_CHAIN = {5, 16, 17, 18, 19};
    private static final float[] NECK_YAW_W = {0.14F, 0.19F, 0.21F, 0.22F, 0.24F};
    private static final float[] NECK_PITCH_W = {0.16F, 0.20F, 0.22F, 0.22F, 0.20F};

    private static final int[][] CHEST_FEATHERS_L = {{97, 98}, {99, 100}, {101, 102}, {103, 104}, {105, 106}};
    private static final int[][] CHEST_FEATHERS_R = {{6, 7}, {8, 9}, {10, 11}, {12, 13}, {14, 15}};
    private static final int[][] NECK_FEATHERS_L = {{113, 114}, {115, 116}};
    private static final int[][] NECK_FEATHERS_R = {{34, 35}, {37, 38}};

    private static final int[][] FINGERS_L = {{123, 124, 125}, {126, 127, 128}, {129, 130, 131}};
    private static final int[][] FINGERS_R = {{45, 46, 47}, {48, 49, 50}, {51, 52, 53}};

    private static final int[] WING_MID_L = {142, 143, 144, 145, 146, 147};
    private static final int[] WING_MID_R = {64, 65, 66, 67, 68, 69};
    private static final int[] WING_RING_L = {152, 153, 154, 155, 156};
    private static final int[] WING_RING_R = {74, 75, 76, 77, 78};
    private static final int[] WING_PINKY_L = {148, 149, 150, 151};
    private static final int[] WING_PINKY_R = {70, 71, 72, 73};
    private static final int[] WING_THUMB_L = {137, 138, 139};
    private static final int[] WING_THUMB_R = {59, 60, 61};

    private static final int[][] TAIL_FORKS = {{161, 93}, {162, 94}, {163, 95}};

    private static ResourceLocation texture(String name) {
        return new ResourceLocation(CastoriceScytheMod.MOD_ID,
                "textures/entity/pollux_dragon/pollux_" + name + ".png");
    }

    private enum PartSpec {
        BODY("body", 0, 0, 0),
        JAW("jaw", 0, 1.577F, 1.027F),
        LEFT("wing_l", .167F, .418F, .407F),
        RIGHT("wing_r", -.167F, .418F, .407F),
        TAIL("tail", 0, -.008F, -1.590F);

        final String name;
        final float px, py, pz;

        PartSpec(String name, float x, float y, float z) {
            this.name = name;
            this.px = x;
            this.py = y;
            this.pz = z;
        }
    }

    private static final class PartMesh {
        final int vertexCount;
        final float[] restX, restY, restZ;
        final float[] normX, normY, normZ;
        final float[] uvU, uvV;
        final int[] skinTris;
        final int[] wingTris;

        // Per-vertex LBS skin weights (loaded from pollux_skeleton.bin)
        byte[] influenceCount;
        int[] boneIndices;
        float[] boneWeights;

        // Reusable posed vertex output buffers (zero per-frame heap allocation)
        final float[] posedX, posedY, posedZ;
        final float[] posedNx, posedNy, posedNz;

        PartMesh(int vertexCount,
                 float[] restX, float[] restY, float[] restZ,
                 float[] normX, float[] normY, float[] normZ,
                 float[] uvU, float[] uvV,
                 int[] skinTris, int[] wingTris) {
            this.vertexCount = vertexCount;
            this.restX = restX;
            this.restY = restY;
            this.restZ = restZ;
            this.normX = normX;
            this.normY = normY;
            this.normZ = normZ;
            this.uvU = uvU;
            this.uvV = uvV;
            this.skinTris = skinTris;
            this.wingTris = wingTris;
            this.posedX = new float[vertexCount];
            this.posedY = new float[vertexCount];
            this.posedZ = new float[vertexCount];
            this.posedNx = new float[vertexCount];
            this.posedNy = new float[vertexCount];
            this.posedNz = new float[vertexCount];
        }
    }

    private final PartMesh[] parts = new PartMesh[PartSpec.values().length];
    private final int boneCount;
    private final int[] boneParent;
    private final float[] bindX, bindY, bindZ;

    // Reusable per-frame FK workspace (render thread only)
    private final Quaternionf[] localRot;
    private final Quaternionf[] worldRot;
    // 12 floats per bone: [m00, m01, m02, tx, m10, m11, m12, ty, m20, m21, m22, tz]
    private final float[] skinMat;

    PolluxDragonMesh(ResourceManager resources) {
        for (PartSpec spec : PartSpec.values()) {
            var file = new ResourceLocation(CastoriceScytheMod.MOD_ID,
                    "models/entity/pollux_dragon/pollux_" + spec.name + ".obj");
            try (var input = resources.openAsReader(file)) {
                parts[spec.ordinal()] = readObj(input, spec);
            } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException e) {
                throw new IllegalStateException("Cannot read " + file, e);
            }
        }

        try (var dis = new DataInputStream(new BufferedInputStream(resources.open(SKELETON_BIN)))) {
            int magic = dis.readInt();
            if (magic != 0x504C5831) { // "PLX1"
                throw new IOException("Invalid Pollux skeleton magic: 0x" + Integer.toHexString(magic));
            }
            this.boneCount = dis.readUnsignedShort();
            int partCount = dis.readUnsignedShort();
            if (partCount != parts.length) {
                throw new IOException("Skeleton part count mismatch: " + partCount + " != " + parts.length);
            }
            this.boneParent = new int[boneCount];
            this.bindX = new float[boneCount];
            this.bindY = new float[boneCount];
            this.bindZ = new float[boneCount];
            this.localRot = new Quaternionf[boneCount];
            this.worldRot = new Quaternionf[boneCount];
            this.skinMat = new float[boneCount * 12];
            for (int i = 0; i < boneCount; i++) {
                boneParent[i] = dis.readShort();
                bindX[i] = dis.readFloat();
                bindY[i] = dis.readFloat();
                bindZ[i] = dis.readFloat();
                localRot[i] = new Quaternionf();
                worldRot[i] = new Quaternionf();
            }

            for (int p = 0; p < partCount; p++) {
                PartMesh part = parts[p];
                int nVerts = dis.readInt();
                if (nVerts != part.vertexCount) {
                    throw new IOException("Vertex count mismatch for part " + p + ": " + nVerts + " != " + part.vertexCount);
                }
                byte[] counts = new byte[nVerts];
                int[] bids = new int[nVerts * 4];
                float[] ws = new float[nVerts * 4];
                for (int v = 0; v < nVerts; v++) {
                    int cnt = dis.readUnsignedByte();
                    counts[v] = (byte) cnt;
                    int base = v * 4;
                    for (int k = 0; k < cnt; k++) {
                        bids[base + k] = dis.readUnsignedByte();
                        ws[base + k] = dis.readUnsignedShort() / 65535.0F;
                    }
                }
                part.influenceCount = counts;
                part.boneIndices = bids;
                part.boneWeights = ws;
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + SKELETON_BIN, e);
        }
    }

    private static PartMesh readObj(BufferedReader input, PartSpec spec) throws IOException {
        var positions = new ArrayList<Vector3f>(4096);
        var normals = new ArrayList<Vector3f>(4096);
        var uvUList = new ArrayList<Float>(4096);
        var uvVList = new ArrayList<Float>(4096);
        var skinTris = new ArrayList<Integer>(8192);
        var wingTris = new ArrayList<Integer>(4096);
        List<Integer> group = null;

        for (String line; (line = input.readLine()) != null; ) {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] t = SPACE.split(line);
            switch (t[0]) {
                case "v" -> positions.add(new Vector3f(
                        Float.parseFloat(t[1]) + spec.px,
                        Float.parseFloat(t[2]) + spec.py,
                        Float.parseFloat(t[3]) + spec.pz));
                case "vn" -> normals.add(new Vector3f(
                        Float.parseFloat(t[1]), Float.parseFloat(t[2]), Float.parseFloat(t[3])).normalize());
                case "vt" -> {
                    uvUList.add(Float.parseFloat(t[1]));
                    uvVList.add(1.0F - Float.parseFloat(t[2]));
                }
                case "usemtl" -> group = switch (t[1]) {
                    case "body", "eyes" -> skinTris;
                    case "wings" -> wingTris;
                    default -> throw new IOException("Unknown material: " + t[1]);
                };
                case "f" -> {
                    if (t.length != 4 || group == null) {
                        throw new IOException("Expected a material and triangle: " + line);
                    }
                    for (int k = 1; k <= 3; k++) {
                        String[] ref = t[k].split("/");
                        if (ref.length != 3 || !ref[0].equals(ref[1]) || !ref[0].equals(ref[2])) {
                            throw new IOException("Expected matching v/vt/vn indices: " + line);
                        }
                        group.add(Integer.parseInt(ref[0]) - 1);
                    }
                }
            }
        }

        int n = positions.size();
        if (n == 0 || normals.size() != n || uvUList.size() != n) {
            throw new IOException("Mismatched OBJ vertex arrays in " + spec.name);
        }
        float[] rx = new float[n], ry = new float[n], rz = new float[n];
        float[] nx = new float[n], ny = new float[n], nz = new float[n];
        float[] uu = new float[n], vv = new float[n];
        for (int i = 0; i < n; i++) {
            Vector3f p = positions.get(i);
            Vector3f nm = normals.get(i);
            rx[i] = p.x; ry[i] = p.y; rz[i] = p.z;
            nx[i] = nm.x; ny[i] = nm.y; nz[i] = nm.z;
            uu[i] = uvUList.get(i);
            vv[i] = uvVList.get(i);
        }
        return new PartMesh(n, rx, ry, rz, nx, ny, nz, uu, vv, toIntArray(skinTris), toIntArray(wingTris));
    }

    private static int[] toIntArray(List<Integer> list) {
        int[] arr = new int[list.size()];
        for (int i = 0; i < arr.length; i++) {
            arr[i] = list.get(i);
        }
        return arr;
    }

    private void setBoneEuler(int boneId, float rxDeg, float ryDeg, float rzDeg) {
        Quaternionf q = localRot[boneId].identity();
        if (Math.abs(ryDeg) > 1e-4F) q.rotateY(ryDeg * DEG_TO_RAD);
        if (Math.abs(rxDeg) > 1e-4F) q.rotateX(rxDeg * DEG_TO_RAD);
        if (Math.abs(rzDeg) > 1e-4F) q.rotateZ(rzDeg * DEG_TO_RAD);
    }

    /**
     * Evaluates all 165 bones in topological order for the current dragon pose.
     * Call before {@link #getPosedBreathOrigin} and {@link #draw}.
     */
    void evaluatePose(
            float age, float wingPhase, float breathBlend, float diveBlend,
            float headYawDeg, float headPitchDeg, float jawDeg
    ) {
        for (int i = 0; i < boneCount; i++) {
            localRot[i].identity();
        }

        float soar = Math.max(0.0F, 1.0F - diveBlend);
        float sFlap = Mth.sin(wingPhase);
        float cFlap = Mth.cos(wingPhase);

        // 1. Spine (upper_body 1..4 & lower_body 79)
        float spineRxBase = soar * (2.2F * cFlap - 3.5F * breathBlend) + diveBlend * 4.5F;
        float spineRyTurn = soar * (-2.2F * (1.0F - breathBlend)) + headYawDeg * 0.045F;
        setBoneEuler(1, spineRxBase * 0.5F, spineRyTurn * 0.6F, 0.0F);
        setBoneEuler(2, spineRxBase * 0.8F, spineRyTurn * 0.9F, 0.0F);
        setBoneEuler(3, spineRxBase * 1.0F, spineRyTurn * 1.1F, 0.0F);
        setBoneEuler(4, spineRxBase * 1.1F - 4.0F * breathBlend, spineRyTurn * 1.3F, 0.0F);
        setBoneEuler(79, -1.8F * cFlap * soar + diveBlend * 3.0F, soar * 2.0F, 0.0F);

        // 2. 4-Segment Neck (5, 16, 17, 18) + Head (19) with smooth organic look-at distribution
        float remYaw = headYawDeg * 0.82F;
        float neckWaveY = 3.0F * Mth.sin(age * 0.14F) * soar * (1.0F - 0.6F * breathBlend);
        float neckWaveX = 2.5F * Mth.cos(age * 0.17F) * soar;
        for (int idx = 0; idx < NECK_CHAIN.length; idx++) {
            float nYaw = remYaw * NECK_YAW_W[idx] + neckWaveY * (idx < 4 ? 0.4F : -0.3F);
            float nPitch = headPitchDeg * NECK_PITCH_W[idx] + neckWaveX * (idx < 3 ? 0.5F : -0.2F);
            float nRoll = -nYaw * 0.18F;
            setBoneEuler(NECK_CHAIN[idx], nPitch, nYaw, nRoll);
        }

        // 3. Lower Jaw (25) + 5-Segment Tongue (28..32) + Secondary Feathers
        setBoneEuler(BONE_LOWER_JAW, jawDeg, 0.0F, 0.0F);
        float tongueCurl = 0.25F + 0.75F * breathBlend;
        for (int k = 0; k < 5; k++) {
            float tRx = (3.5F * Mth.sin(age * 0.45F - k * 0.7F) - 2.0F) * tongueCurl;
            float tRy = 2.8F * Mth.cos(age * 0.35F - k * 0.6F) * tongueCurl;
            setBoneEuler(28 + k, tRx, tRy, 0.0F);
        }

        float flutter = Mth.sin(age * 0.38F);
        float flutter2 = Mth.cos(age * 0.31F);
        for (int side = 1; side >= -1; side -= 2) {
            boolean isL = side == 1;
            float s = side;
            // Head feathers
            int hf1 = isL ? 108 : 21;
            int hf2 = isL ? 109 : 22;
            setBoneEuler(hf1, 5.0F * flutter + 8.0F * breathBlend, s * (6.0F * breathBlend + 3.0F * flutter2), s * (4.0F * flutter));
            setBoneEuler(hf2, 7.0F * flutter2 + 6.0F * diveBlend, s * 4.0F * flutter, 0.0F);
            // Neck feathers
            int[][] nPairs = isL ? NECK_FEATHERS_L : NECK_FEATHERS_R;
            for (int[] pair : nPairs) {
                setBoneEuler(pair[0], 4.0F * flutter + 6.0F * diveBlend, s * 5.0F * breathBlend, s * 4.0F * flutter2);
                setBoneEuler(pair[1], 6.0F * flutter2 + 8.0F * diveBlend, 0.0F, 0.0F);
            }
            // Chest feathers
            int[][] cPairs = isL ? CHEST_FEATHERS_L : CHEST_FEATHERS_R;
            for (int ci = 0; ci < cPairs.length; ci++) {
                float ph = Mth.sin(age * 0.34F - ci * 0.6F);
                setBoneEuler(cPairs[ci][0], 4.0F * ph + 5.0F * breathBlend, s * 6.0F * breathBlend, s * 4.0F * ph);
                setBoneEuler(cPairs[ci][1], 6.0F * ph + 7.0F * diveBlend, 0.0F, 0.0F);
            }
        }

        // 4. Forearms, Elbows, Wrists & All 4 Claw Fingers per Hand
        for (int side = 1; side >= -1; side -= 2) {
            boolean isL = side == 1;
            float s = side;
            float phaseOff = isL ? 0.0F : 0.55F;
            float clawPulse = Mth.sin(wingPhase - 0.6F + phaseOff);
            float clawPulse2 = Mth.cos(age * 0.19F + phaseOff);

            float armRx = soar * (-22.0F + 10.0F * clawPulse - 16.0F * breathBlend) + diveBlend * (-64.0F);
            float armRy = s * (soar * (8.0F + 6.0F * clawPulse2 + 10.0F * breathBlend) + diveBlend * 8.0F);
            float armRz = s * (soar * (12.0F + 5.0F * sFlap + 14.0F * breathBlend) + diveBlend * 10.0F);

            float elbowRx = soar * (-46.0F - 12.0F * clawPulse - 6.0F * breathBlend) + diveBlend * (-22.0F);
            float elbowRy = s * (soar * (-8.0F - 6.0F * breathBlend) + diveBlend * (-8.0F));

            float wristRx = soar * (16.0F + 10.0F * clawPulse2 - 12.0F * breathBlend) + diveBlend * 18.0F;
            float wristRy = s * (soar * (-12.0F + 10.0F * clawPulse) + diveBlend * (-16.0F));
            float wristRz = s * (soar * (-8.0F + 14.0F * breathBlend) + diveBlend * 14.0F);

            setBoneEuler(isL ? 119 : 41, armRx, armRy, armRz);
            setBoneEuler(isL ? 120 : 42, elbowRx, elbowRy, 0.0F);
            setBoneEuler(isL ? 122 : 44, wristRx, wristRy, wristRz);

            float baseCurl = soar * (28.0F + 12.0F * clawPulse2 - 36.0F * breathBlend) + diveBlend * (-10.0F);
            float flareBoost = breathBlend + diveBlend;
            int[][] fingers = isL ? FINGERS_L : FINGERS_R;
            for (int fi = 0; fi < fingers.length; fi++) {
                float splay = (fi - 1) * (10.0F * breathBlend + 14.0F * diveBlend + 4.0F);
                float curlF = baseCurl + fi * 4.0F;
                setBoneEuler(fingers[fi][0], splay, 0.0F, -s * curlF * 0.85F);
                setBoneEuler(fingers[fi][1], 0.0F, 0.0F, -s * (curlF * 1.15F + 14.0F * flareBoost));
                setBoneEuler(fingers[fi][2], 0.0F, 0.0F, -s * (curlF * 1.10F + 18.0F * flareBoost));
            }
            int t0 = isL ? 132 : 54;
            int t1 = isL ? 133 : 55;
            int t2 = isL ? 134 : 56;
            float thumbCurl = baseCurl * 0.75F;
            setBoneEuler(t0, -10.0F * flareBoost, s * (-12.0F * flareBoost), -s * thumbCurl * 0.6F);
            setBoneEuler(t1, 0.0F, 0.0F, -s * thumbCurl);
            setBoneEuler(t2, 0.0F, 0.0F, -s * (thumbCurl + 12.0F));
        }

        // 5. Hind Legs, Knees, Ankles & Talons (streamlined back in flight/dive, bracing in breath)
        for (int side = 1; side >= -1; side -= 2) {
            boolean isL = side == 1;
            float s = side;
            float lWave = Mth.sin(wingPhase - 1.0F + (isL ? 0.0F : 0.45F));
            float legRx = soar * (42.0F + 8.0F * lWave - 16.0F * breathBlend) + diveBlend * 66.0F;
            float legRz = s * (soar * (6.0F + 8.0F * breathBlend) + diveBlend * 4.0F);
            float kneeRx = soar * (18.0F - 6.0F * lWave + 14.0F * breathBlend) + diveBlend * 10.0F;
            float ankleRx = soar * (-24.0F + 8.0F * lWave) + diveBlend * (-14.0F);
            float footRx = soar * (24.0F + 10.0F * lWave - 12.0F * breathBlend) + diveBlend * 36.0F;
            setBoneEuler(isL ? 157 : 80, legRx, 0.0F, legRz);
            setBoneEuler(isL ? 158 : 81, kneeRx, 0.0F, 0.0F);
            setBoneEuler(isL ? 159 : 82, ankleRx, 0.0F, 0.0F);
            setBoneEuler(isL ? 160 : 83, footRx, 0.0F, 0.0F);
        }

        // 6. Multi-Segment Aerodynamic Wings (Shoulder -> Elbow -> Wrist -> Trailing Spars)
        float wShoulderFlap = 26.0F * sFlap - 5.0F;
        float wElbowLag = Mth.sin(wingPhase - 0.72F);
        float wElbowCos = Mth.cos(wingPhase - 0.72F);
        float wWristLag = Mth.sin(wingPhase - 1.38F);
        float wWristCos = Mth.cos(wingPhase - 1.38F);

        for (int side = 1; side >= -1; side -= 2) {
            boolean isL = side == 1;
            float s = side;
            float shRz = s * (soar * (wShoulderFlap + 6.0F * breathBlend) + diveBlend * (-26.0F));
            float shRy = s * (soar * (9.0F * cFlap - 6.0F * breathBlend) + diveBlend * 26.0F);
            float shRx = soar * (7.0F * cFlap) + diveBlend * 10.0F;

            float elRz = s * (soar * (14.0F * wElbowLag - 4.0F) + diveBlend * (-12.0F));
            float elRy = s * (soar * (8.0F * wElbowCos) + diveBlend * 14.0F);

            float wrRz = s * (soar * (18.0F * wWristLag) + diveBlend * (-8.0F));
            float wrRy = s * (soar * (7.0F * wWristCos) + diveBlend * 14.0F);
            float wrRx = soar * (5.0F * wWristCos);

            setBoneEuler(isL ? 135 : 57, shRx, shRy, shRz);
            setBoneEuler(isL ? 136 : 58, 0.0F, elRy, elRz);
            setBoneEuler(isL ? 140 : 62, wrRx, wrRy, wrRz);

            int[] mid = isL ? WING_MID_L : WING_MID_R;
            int[] ring = isL ? WING_RING_L : WING_RING_R;
            int[] pinky = isL ? WING_PINKY_L : WING_PINKY_R;
            int[] thumb = isL ? WING_THUMB_L : WING_THUMB_R;

            for (int k = 0; k < mid.length; k++) {
                float w = Mth.sin(wingPhase - 1.7F - k * 0.24F);
                setBoneEuler(mid[k], 0.0F, s * (diveBlend * 5.0F), s * (soar * 4.5F * w));
            }
            for (int k = 0; k < ring.length; k++) {
                float w = Mth.sin(wingPhase - 1.9F - k * 0.28F);
                setBoneEuler(ring[k], soar * 3.0F * w, s * (diveBlend * 6.0F), s * (soar * 5.0F * w));
            }
            for (int k = 0; k < pinky.length; k++) {
                float w = Mth.sin(wingPhase - 2.1F - k * 0.30F);
                setBoneEuler(pinky[k], soar * 4.0F * w, s * (diveBlend * 6.0F), s * (soar * 5.5F * w));
            }
            for (int k = 0; k < thumb.length; k++) {
                float w = Mth.sin(wingPhase - 1.2F - k * 0.30F);
                setBoneEuler(thumb[k], soar * 4.0F * w, s * (diveBlend * 10.0F), s * (soar * 5.0F * w));
            }
        }

        // 7. 9-Segment S-Wave Tail (84..92) + Twin Forked Crescent Tips
        float tailFreq = 0.17F + 0.16F * diveBlend;
        float tailAmpY = soar * 7.5F + diveBlend * 3.5F;
        float tailAmpX = soar * 4.2F + diveBlend * 2.4F;
        float orbitArc = soar * (2.2F * (1.0F - breathBlend));
        for (int k = 0; k < 9; k++) {
            float frac = 0.65F + 0.55F * (k / 8.0F);
            float ty = tailAmpY * frac * Mth.sin(age * tailFreq - k * 0.56F) + orbitArc;
            float tx = tailAmpX * frac * Mth.cos(age * (tailFreq * 0.78F) - k * 0.48F) - diveBlend * 2.0F;
            setBoneEuler(84 + k, tx, ty, 0.0F);
        }
        float flare = 3.0F + 4.0F * breathBlend;
        for (int k = 0; k < TAIL_FORKS.length; k++) {
            float wy = (6.0F * soar + 4.0F * diveBlend) * Mth.sin(age * tailFreq - (9 + k) * 0.56F);
            float wx = (4.5F * soar + 3.0F * diveBlend) * Mth.cos(age * (tailFreq * 0.78F) - (9 + k) * 0.48F);
            setBoneEuler(TAIL_FORKS[k][0], wx, wy + flare, 0.0F);
            setBoneEuler(TAIL_FORKS[k][1], wx, wy - flare, 0.0F);
        }

        // Hierarchical Forward Kinematics -> flat 3x4 skinning matrices (parent < i guaranteed)
        for (int i = 0; i < boneCount; i++) {
            int p = boneParent[i];
            Quaternionf ri = worldRot[i];
            if (p < 0) {
                ri.set(localRot[i]);
            } else {
                worldRot[p].mul(localRot[i], ri);
            }
            float qx = ri.x, qy = ri.y, qz = ri.z, qw = ri.w;
            float xx = qx * qx, yy = qy * qy, zz = qz * qz;
            float xy = qx * qy, xz = qx * qz, yz = qy * qz;
            float wx = qw * qx, wy = qw * qy, wz = qw * qz;

            float m00 = 1.0F - 2.0F * (yy + zz), m01 = 2.0F * (xy - wz),        m02 = 2.0F * (xz + wy);
            float m10 = 2.0F * (xy + wz),        m11 = 1.0F - 2.0F * (xx + zz), m12 = 2.0F * (yz - wx);
            float m20 = 2.0F * (xz - wy),        m21 = 2.0F * (yz + wx),        m22 = 1.0F - 2.0F * (xx + yy);

            float bx = bindX[i], by = bindY[i], bz = bindZ[i];
            float pivX, pivY, pivZ;
            if (p < 0) {
                pivX = bx; pivY = by; pivZ = bz;
            } else {
                int po = p * 12;
                pivX = skinMat[po]     * bx + skinMat[po + 1]  * by + skinMat[po + 2]  * bz + skinMat[po + 3];
                pivY = skinMat[po + 4] * bx + skinMat[po + 5]  * by + skinMat[po + 6]  * bz + skinMat[po + 7];
                pivZ = skinMat[po + 8] * bx + skinMat[po + 9]  * by + skinMat[po + 10] * bz + skinMat[po + 11];
            }

            int o = i * 12;
            skinMat[o]      = m00; skinMat[o + 1]  = m01; skinMat[o + 2]  = m02;
            skinMat[o + 3]  = pivX - (m00 * bx + m01 * by + m02 * bz);
            skinMat[o + 4]  = m10; skinMat[o + 5]  = m11; skinMat[o + 6]  = m12;
            skinMat[o + 7]  = pivY - (m10 * bx + m11 * by + m12 * bz);
            skinMat[o + 8]  = m20; skinMat[o + 9]  = m21; skinMat[o + 10] = m22;
            skinMat[o + 11] = pivZ - (m20 * bx + m21 * by + m22 * bz);
        }
    }

    /**
     * Computes exact animated lip midpoint in domain-local space using the posed upper_jaw (36) and lower_jaw (25)
     * bones, matching the renderer's {@code T * Ry * Rx * Rz * S} transform order.
     */
    Vec3 getPosedBreathOrigin(float x, float y, float z, float yawDeg, float pitchDeg, float rollDeg, float scale) {
        int uo = BONE_UPPER_JAW * 12;
        float ux = skinMat[uo]     * UPPER_LIP_X + skinMat[uo + 1]  * UPPER_LIP_Y + skinMat[uo + 2]  * UPPER_LIP_Z + skinMat[uo + 3];
        float uy = skinMat[uo + 4] * UPPER_LIP_X + skinMat[uo + 5]  * UPPER_LIP_Y + skinMat[uo + 6]  * UPPER_LIP_Z + skinMat[uo + 7];
        float uz = skinMat[uo + 8] * UPPER_LIP_X + skinMat[uo + 9]  * UPPER_LIP_Y + skinMat[uo + 10] * UPPER_LIP_Z + skinMat[uo + 11];

        int lo = BONE_LOWER_JAW * 12;
        float lx = skinMat[lo]     * LOWER_LIP_X + skinMat[lo + 1]  * LOWER_LIP_Y + skinMat[lo + 2]  * LOWER_LIP_Z + skinMat[lo + 3];
        float ly = skinMat[lo + 4] * LOWER_LIP_X + skinMat[lo + 5]  * LOWER_LIP_Y + skinMat[lo + 6]  * LOWER_LIP_Z + skinMat[lo + 7];
        float lz = skinMat[lo + 8] * LOWER_LIP_X + skinMat[lo + 9]  * LOWER_LIP_Y + skinMat[lo + 10] * LOWER_LIP_Z + skinMat[lo + 11];

        Vector3f mid = new Vector3f((ux + lx) * 0.5F, (uy + ly) * 0.5F, (uz + lz) * 0.5F);
        mid.mul(scale);
        mid.rotate(Axis.ZP.rotationDegrees(rollDeg));
        mid.rotate(Axis.XP.rotationDegrees(pitchDeg));
        mid.rotate(Axis.YP.rotationDegrees(yawDeg));
        mid.add(x, y, z);
        return new Vec3(mid.x, mid.y, mid.z);
    }

    /** Skins all 29,890 vertices with the currently evaluated skeleton and renders all 4 passes. */
    void draw(PoseStack stack, MultiBufferSource buffers, int light, float alpha) {
        PoseStack.Pose pose = stack.last();
        Matrix4f pm = pose.pose();
        Matrix3f nm = pose.normal();

        float pm00 = pm.m00(), pm01 = pm.m10(), pm02 = pm.m20(), pm03 = pm.m30();
        float pm10 = pm.m01(), pm11 = pm.m11(), pm12 = pm.m21(), pm13 = pm.m31();
        float pm20 = pm.m02(), pm21 = pm.m12(), pm22 = pm.m22(), pm23 = pm.m32();

        float nm00 = nm.m00(), nm01 = nm.m10(), nm02 = nm.m20();
        float nm10 = nm.m01(), nm11 = nm.m11(), nm12 = nm.m21();
        float nm20 = nm.m02(), nm21 = nm.m12(), nm22 = nm.m22();

        float[] sm = this.skinMat;
        for (PartMesh part : parts) {
            int count = part.vertexCount;
            float[] rx = part.restX, ry = part.restY, rz = part.restZ;
            float[] rnx = part.normX, rny = part.normY, rnz = part.normZ;
            float[] px = part.posedX, py = part.posedY, pz = part.posedZ;
            float[] pnx = part.posedNx, pny = part.posedNy, pnz = part.posedNz;
            byte[] infCnt = part.influenceCount;
            int[] bids = part.boneIndices;
            float[] ws = part.boneWeights;

            for (int v = 0; v < count; v++) {
                float vx = rx[v], vy = ry[v], vz = rz[v];
                float vnx = rnx[v], vny = rny[v], vnz = rnz[v];
                int c = infCnt[v];
                int base = v * 4;

                float sx = 0.0F, sy = 0.0F, sz = 0.0F;
                float snx = 0.0F, sny = 0.0F, snz = 0.0F;
                for (int k = 0; k < c; k++) {
                    float w = ws[base + k];
                    int o = bids[base + k] * 12;
                    sx += w * (sm[o]     * vx + sm[o + 1]  * vy + sm[o + 2]  * vz + sm[o + 3]);
                    sy += w * (sm[o + 4] * vx + sm[o + 5]  * vy + sm[o + 6]  * vz + sm[o + 7]);
                    sz += w * (sm[o + 8] * vx + sm[o + 9]  * vy + sm[o + 10] * vz + sm[o + 11]);
                    snx += w * (sm[o]     * vnx + sm[o + 1]  * vny + sm[o + 2]  * vnz);
                    sny += w * (sm[o + 4] * vnx + sm[o + 5]  * vny + sm[o + 6]  * vnz);
                    snz += w * (sm[o + 8] * vnx + sm[o + 9]  * vny + sm[o + 10] * vnz);
                }

                // Transform into camera-relative pose space
                px[v] = pm00 * sx + pm01 * sy + pm02 * sz + pm03;
                py[v] = pm10 * sx + pm11 * sy + pm12 * sz + pm13;
                pz[v] = pm20 * sx + pm21 * sy + pm22 * sz + pm23;

                float tnx = nm00 * snx + nm01 * sny + nm02 * snz;
                float tny = nm10 * snx + nm11 * sny + nm12 * snz;
                float tnz = nm20 * snx + nm21 * sny + nm22 * snz;
                float invLen = 1.0F / Mth.sqrt(Math.max(1e-12F, tnx * tnx + tny * tny + tnz * tnz));
                pnx[v] = tnx * invLen;
                pny[v] = tny * invLen;
                pnz[v] = tnz * invLen;
            }
        }

        int fade = Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F);
        int baseColor = (fade << 24) | 0xFFFFFF;
        // eyes blends ONE + ONE, so fade RGB as well as alpha.
        int glowColor = fade * 0x01010101;
        // Keep the translucent spectral dragon softly lit at night or underground without washing out daylight.
        int spectralLight = LightTexture.pack(
                Math.max(11, LightTexture.block(light)),
                Math.max(12, LightTexture.sky(light))
        );

        emitPass(buffers.getBuffer(RenderType.entityTranslucent(BODY)), false, false, baseColor, spectralLight);
        emitPass(buffers.getBuffer(RenderType.entityTranslucent(WING)), true, false, baseColor, spectralLight);
        emitPass(buffers.getBuffer(RenderType.eyes(BODY_GLOW)), false, false, glowColor, LightTexture.FULL_BRIGHT);
        emitPass(buffers.getBuffer(RenderType.eyes(WING_GLOW)), true, true, glowColor, LightTexture.FULL_BRIGHT);
    }

    private void emitPass(VertexConsumer out, boolean wing, boolean doubleSided, int color, int light) {
        for (PartMesh part : parts) {
            int[] tris = wing ? part.wingTris : part.skinTris;
            if (tris.length == 0) continue;
            float[] px = part.posedX, py = part.posedY, pz = part.posedZ;
            float[] nx = part.posedNx, ny = part.posedNy, nz = part.posedNz;
            float[] uu = part.uvU, vv = part.uvV;

            for (int i = 0; i < tris.length; i += 3) {
                int a = tris[i], b = tris[i + 1], c = tris[i + 2];
                // NEW_ENTITY uses QUADS. The second triangle (A,C,C) is degenerate.
                out.vertex(px[a], py[a], pz[a]).color(color).uv(uu[a], vv[a]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx[a], ny[a], nz[a]).endVertex();
                out.vertex(px[b], py[b], pz[b]).color(color).uv(uu[b], vv[b]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx[b], ny[b], nz[b]).endVertex();
                out.vertex(px[c], py[c], pz[c]).color(color).uv(uu[c], vv[c]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx[c], ny[c], nz[c]).endVertex();
                out.vertex(px[c], py[c], pz[c]).color(color).uv(uu[c], vv[c]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx[c], ny[c], nz[c]).endVertex();
                if (doubleSided) {
                    // Only eyes culls back faces. Make thin PMX wing membranes glow on either side.
                    out.vertex(px[a], py[a], pz[a]).color(color).uv(uu[a], vv[a]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx[a], ny[a], nz[a]).endVertex();
                    out.vertex(px[c], py[c], pz[c]).color(color).uv(uu[c], vv[c]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx[c], ny[c], nz[c]).endVertex();
                    out.vertex(px[b], py[b], pz[b]).color(color).uv(uu[b], vv[b]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx[b], ny[b], nz[b]).endVertex();
                    out.vertex(px[b], py[b], pz[b]).color(color).uv(uu[b], vv[b]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx[b], ny[b], nz[b]).endVertex();
                }
            }
        }
    }

    // The server sets a 16-tick breath window. Smooth roar open -> hold -> close.
    static float breathJawDegrees(float ticksLeft) {
        float t = Mth.clamp(Math.min((16.0F - ticksLeft) / 2.5F, ticksLeft / 3.8F), 0.0F, 1.0F);
        return 26.0F * t * t * (3.0F - 2.0F * t);
    }
}
