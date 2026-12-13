package me.skaffy.client.glass;

import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class ShardParticle extends SingleQuadParticle {
	private static final double BOUNCE = 0.28;
	private static final double SLIDE = 0.55;
	private static final double REST_SPEED = 0.03;

	private static final Vector3f[] NORMALS = {
		new Vector3f(0, 1, 0), new Vector3f(0, -1, 0), new Vector3f(1, 0, 0), new Vector3f(-1, 0, 0), new Vector3f(0, 0, 1), new Vector3f(0, 0, -1)
	};
	private static final Quaternionf[] FACE_TURNS = {
		new Quaternionf().rotateX(-Mth.HALF_PI), new Quaternionf().rotateX(Mth.HALF_PI), new Quaternionf().rotateY(Mth.HALF_PI),
		new Quaternionf().rotateY(-Mth.HALF_PI), new Quaternionf(), new Quaternionf().rotateY(Mth.PI)
	};

	private final SingleQuadParticle.Layer layer;
	private final float uo;
	private final float vo;
	private final float cut;
	private final float baseR;
	private final float baseG;
	private final float baseB;
	private final float spin;
	private final float tilt;
	private final float lift;
	private final float glintPhase;
	private final float glintSpeed;
	private boolean resting;
	private int restTicks;
	private float glint = 1.0F;

	private final boolean solid;
	private final int tiles;
	private final float halfWidth;
	private final float halfThick;
	private final Quaternionf rot = new Quaternionf();
	private final Quaternionf oRot = new Quaternionf();
	private final Quaternionf restRot;
	private final Vector3f spinAxis;
	private float spinSpeed;
	private int kickCooldown;
	private final net.minecraft.world.level.block.@org.jspecify.annotations.Nullable SoundType clickSound;

	static final int FOREVER = Integer.MAX_VALUE / 4;

	ShardParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, TextureAtlasSprite sprite, int rgb, float size,
		int lifetime, boolean solid, boolean plates, net.minecraft.world.level.block.@org.jspecify.annotations.Nullable SoundType clickSound) {
		super(level, x, y, z, sprite);
		this.xd = xd;
		this.yd = yd;
		this.zd = zd;
		this.gravity = 1.0F;
		this.friction = 0.985F;
		this.quadSize = size * (0.5F + this.random.nextFloat());
		this.cut = 0.12F + this.random.nextFloat() * 0.18F;
		this.uo = this.random.nextFloat() * (1.0F - this.cut);
		this.vo = this.random.nextFloat() * (1.0F - this.cut);
		float shade = 0.85F + this.random.nextFloat() * 0.15F;
		this.baseR = ((rgb >> 16) & 0xFF) / 255.0F * shade;
		this.baseG = ((rgb >> 8) & 0xFF) / 255.0F * shade;
		this.baseB = (rgb & 0xFF) / 255.0F * shade;
		this.rCol = this.baseR;
		this.gCol = this.baseG;
		this.bCol = this.baseB;
		this.alpha = 0.95F;
		this.lifetime = lifetime >= FOREVER ? FOREVER : Math.max(lifetime + this.random.nextInt(Math.max(lifetime / 4, 1)), 2);
		this.clickSound = clickSound;
		if (clickSound != null) {
			GlassShatter.track(this);
		}
		this.spin = (this.random.nextFloat() - 0.5F) * 0.9F;
		this.tilt = this.random.nextFloat() * Mth.TWO_PI;
		this.roll = this.random.nextFloat() * Mth.TWO_PI;
		this.oRoll = this.roll;
		this.layer = SingleQuadParticle.Layer.bySprite(sprite);
		this.lift = 0.004F + this.random.nextFloat() * 0.03F;
		this.glintPhase = this.random.nextFloat() * Mth.TWO_PI;
		this.glintSpeed = 0.05F + this.random.nextFloat() * 0.1F;

		this.solid = solid;
		this.tiles = plates ? 4 : 1 + this.random.nextInt(2);
		this.halfWidth = this.quadSize * 0.8F;
		this.halfThick = this.halfWidth / this.tiles;
		this.restRot = new Quaternionf().rotateY(this.tilt);
		this.rot.rotateXYZ(this.random.nextFloat() * Mth.TWO_PI, this.random.nextFloat() * Mth.TWO_PI, this.random.nextFloat() * Mth.TWO_PI);
		this.oRot.set(this.rot);
		this.spinAxis = new Vector3f(this.random.nextFloat() - 0.5F, this.random.nextFloat() - 0.5F, this.random.nextFloat() - 0.5F);
		if (this.spinAxis.lengthSquared() < 1.0E-4F) {
			this.spinAxis.set(0, 0, 1);
		}
		this.spinAxis.normalize();
		this.spinSpeed = (0.15F + this.random.nextFloat() * 0.35F) * (this.random.nextBoolean() ? 1.0F : -1.0F);
		if (solid) {
			float w = Math.min(this.halfWidth * 2.0F, 0.25F);
			this.setSize(w, Math.min(this.halfThick * 2.0F, w));
		} else {
			this.setSize(Math.min(this.quadSize, 0.2F), Math.min(this.quadSize * 0.5F, 0.1F));
		}
	}

	@Override
	protected SingleQuadParticle.Layer getLayer() {
		return this.layer;
	}

	@Override
	protected float getU0() {
		return this.sprite.getU(this.uo);
	}

	@Override
	protected float getU1() {
		return this.sprite.getU(this.uo + this.cut);
	}

	@Override
	protected float getV0() {
		return this.sprite.getV(this.vo);
	}

	@Override
	protected float getV1() {
		return this.sprite.getV(this.vo + this.cut);
	}

	@Override
	public void extract(final QuadParticleRenderState state, final Camera camera, final float partialTickTime) {
		if (this.solid) {
			this.extractSolid(state, camera, partialTickTime);
			return;
		}
		if (!this.resting) {
			super.extract(state, camera, partialTickTime);
			return;
		}
		Quaternionf flat = new Quaternionf().rotateY(this.tilt).rotateX(-Mth.HALF_PI);
		this.extractRotatedQuad(state, camera, flat, partialTickTime);
	}

	private void extractSolid(QuadParticleRenderState state, Camera camera, float pt) {
		Vec3 cam = camera.position();
		float cx = (float) (Mth.lerp(pt, this.xo, this.x) - cam.x());
		float cy = (float) (Mth.lerp(pt, this.yo, this.y) - cam.y()) + this.halfThick;
		float cz = (float) (Mth.lerp(pt, this.zo, this.z) - cam.z());
		Quaternionf r = this.oRot.slerp(this.rot, pt, new Quaternionf());
		int light = this.getLightCoords(pt);
		float u0 = this.getU0();
		float v0 = this.getV0();
		float du = this.getU1() - u0;
		float dv = this.getV1() - v0;
		Vector3f n = new Vector3f();
		Vector3f off = new Vector3f();
		Quaternionf q = new Quaternionf();
		for (int f = 0; f < 6; f++) {
			Vector3f local = NORMALS[f];
			r.transform(local, n);
			float shade = n.y * n.y * (n.y > 0.0F ? 1.0F : 0.5F) + n.x * n.x * 0.6F + n.z * n.z * 0.8F;
			int color = ARGB.colorFromFloat(this.alpha, Math.min(this.rCol * shade, 1.0F), Math.min(this.gCol * shade, 1.0F),
				Math.min(this.bCol * shade, 1.0F));
			r.mul(FACE_TURNS[f], q);
			if (f < 2) {
				r.transform(off.set(local).mul(this.halfThick));
				state.add(this.layer, cx + off.x, cy + off.y, cz + off.z, q.x, q.y, q.z, q.w, this.halfWidth, u0, u0 + du, v0, v0 + dv, color, light);
				continue;
			}
			float tx = local.z;
			float tz = -local.x;
			float su = du / this.tiles;
			for (int i = 0; i < this.tiles; i++) {
				float along = -this.halfWidth + this.halfThick * (2 * i + 1);
				off.set(local.x * this.halfWidth + tx * along, 0.0F, local.z * this.halfWidth + tz * along);
				r.transform(off);
				float ua = u0 + su * i;
				state.add(this.layer, cx + off.x, cy + off.y, cz + off.z, q.x, q.y, q.z, q.w, this.halfThick, ua, ua + su, v0, v0 + dv / this.tiles,
					color, light);
			}
		}
	}

	@Override
	public void tick() {
		this.xo = this.x;
		this.yo = this.y;
		this.zo = this.z;
		this.oRoll = this.roll;
		this.oRot.set(this.rot);
		if (this.age++ >= this.lifetime) {
			this.remove();
			return;
		}
		this.kick();
		if (!this.resting) {
			this.yd -= 0.04 * this.gravity;
			this.move(this.xd, this.yd, this.zd);
			this.xd *= this.friction;
			this.yd *= this.friction;
			this.zd *= this.friction;
			this.roll += this.spin;
			if (this.solid && !this.resting) {
				new Quaternionf().rotateAxis(this.spinSpeed, this.spinAxis).mul(this.rot, this.rot);
			}
		} else {
			this.restTicks++;
			if (this.solid) {
				this.rot.slerp(this.restRot, 0.35F);
			}
			if (this.restTicks % 10 == 0 && this.level.noCollision(this.getBoundingBox().move(0.0, -0.06, 0.0))) {
				this.resting = false;
			}
		}
		float t = (float) this.age / this.lifetime;
		this.alpha = t < 0.8F ? 0.95F : 0.95F * (1.0F - (t - 0.8F) / 0.2F);
		this.glint = 1.0F;
		if (this.resting) {
			float wave = Mth.sin(this.glintPhase + this.age * this.glintSpeed);
			this.glint = 1.0F + 0.3F * Math.max(wave * wave * wave, 0.0F);
		}
		this.rCol = Math.min(this.baseR * this.glint, 1.0F);
		this.gCol = Math.min(this.baseG * this.glint, 1.0F);
		this.bCol = Math.min(this.baseB * this.glint, 1.0F);
	}

	@Override
	public void remove() {
		super.remove();
		if (this.clickSound != null) {
			GlassShatter.untrack(this);
		}
	}

	boolean inLevel(ClientLevel level) {
		return this.level == level;
	}

	AABB hitBox() {
		double cy = this.y + (this.solid ? this.halfThick : 0.0);
		double half = Math.max(this.solid ? this.halfWidth : this.quadSize, 0.07);
		double tall = Math.max(this.solid ? this.halfThick : this.quadSize * 0.5, 0.05) + 0.03;
		return new AABB(this.x - half, cy - tall, this.z - half, this.x + half, cy + tall, this.z + half);
	}

	void clickAway() {
		if (this.clickSound != null) {
			this.level.playLocalSound(this.x, this.y, this.z, this.clickSound.getHitSound(), net.minecraft.sounds.SoundSource.BLOCKS, 0.4F,
				1.3F + this.random.nextFloat() * 0.3F, false);
		}
		this.remove();
	}

	private void kick() {
		if (this.kickCooldown > 0) {
			this.kickCooldown--;
			return;
		}
		double py = this.y + (this.solid ? this.halfThick : 0.0);
		for (GlassShatter.Kicker k : GlassShatter.kickers(this.level)) {
			AABB box = k.box();
			if (this.x < box.minX - 0.12 || this.x > box.maxX + 0.12 || this.z < box.minZ - 0.12 || this.z > box.maxZ + 0.12 || py < box.minY - 0.08
				|| py > box.maxY) {
				continue;
			}
			double speed = Math.sqrt(k.vx() * k.vx() + k.vz() * k.vz());
			boolean landing = k.vy() < -0.15;
			if (speed < 0.015 && !landing) {
				continue;
			}
			double dx = this.x - k.cx();
			double dz = this.z - k.cz();
			double len = Math.sqrt(dx * dx + dz * dz);
			if (len < 1.0E-3) {
				double a = this.random.nextDouble() * Math.PI * 2.0;
				dx = Math.cos(a);
				dz = Math.sin(a);
			} else {
				dx /= len;
				dz /= len;
			}
			double light = Mth.clamp(0.1 / Math.max(this.quadSize, 0.02), 0.4, 1.3);
			double push = (speed * 0.7 + (landing ? -k.vy() * 0.35 : 0.0)) * light;
			this.xd += (k.vx() * 0.6 * light + dx * push) * (0.8 + this.random.nextDouble() * 0.4);
			this.zd += (k.vz() * 0.6 * light + dz * push) * (0.8 + this.random.nextDouble() * 0.4);
			this.yd = Math.max(this.yd, Math.min(0.04 + push * (0.5 + this.random.nextDouble() * 0.6), 0.3));
			this.resting = false;
			this.restTicks = 0;
			this.spinSpeed = (float) ((0.15 + push * 3.0) * (this.random.nextBoolean() ? 1.0 : -1.0));
			this.kickCooldown = 3;
			return;
		}
	}

	@Override
	public void move(double xa, double ya, double za) {
		Vec3 wanted = new Vec3(xa, ya, za);
		Vec3 allowed = wanted.lengthSqr() < 1.0E-12 ? wanted
			: Entity.collideBoundingBox(CollisionContext.positionContext(this.y), wanted, this.getBoundingBox(), this.level, List.of());
		if (allowed.lengthSqr() > 0.0) {
			this.setBoundingBox(this.getBoundingBox().move(allowed));
			this.setLocationFromBoundingbox();
		}
		boolean hitY = allowed.y != ya;
		if (allowed.x != xa) {
			this.xd = -this.xd * BOUNCE;
			this.spinSpeed *= 0.7F;
		}
		if (allowed.z != za) {
			this.zd = -this.zd * BOUNCE;
			this.spinSpeed *= 0.7F;
		}
		this.onGround = hitY && ya < 0.0;
		if (hitY) {
			if (this.onGround && Math.abs(ya) < REST_SPEED * 4.0 && this.xd * this.xd + this.zd * this.zd < REST_SPEED * REST_SPEED) {
				this.resting = true;
				this.xd = 0.0;
				this.yd = 0.0;
				this.zd = 0.0;
				this.setPos(this.x, this.y + this.lift, this.z);
				return;
			}
			this.yd = -this.yd * BOUNCE;
			this.xd *= SLIDE;
			this.zd *= SLIDE;
			this.spinSpeed *= 0.6F;
		}
	}
}
