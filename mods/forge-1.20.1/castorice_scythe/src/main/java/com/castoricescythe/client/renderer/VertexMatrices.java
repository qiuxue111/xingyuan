package com.castoricescythe.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Forge 1.20.1 port helper. The 1.21.1 VertexConsumer overloads accept a PoseStack.Pose
 * directly for addVertex/setNormal, while 1.20.1 needs its Matrix4f / Matrix3f. Overload
 * resolution here keeps the rewritten call sites type-safe for both Matrix and Pose arguments.
 */
public final class VertexMatrices {
	private VertexMatrices() {
	}

	public static Matrix4f of(Matrix4f matrix) {
		return matrix;
	}

	public static Matrix4f of(PoseStack.Pose pose) {
		return pose.pose();
	}

	public static Matrix3f normal(PoseStack.Pose pose) {
		return pose.normal();
	}

	public static Matrix3f normal(Matrix3f matrix) {
		return matrix;
	}
}
