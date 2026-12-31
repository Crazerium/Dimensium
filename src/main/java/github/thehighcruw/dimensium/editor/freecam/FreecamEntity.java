/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.freecam;

import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

public class FreecamEntity extends EntityLivingBase {

    private Vec3 frameEye;
    private float framePartial;
    private boolean checkingMedium;

    /** Keep independent render passes and shader queries on the same interpolated eye. */
    public void beginFrame(float partial) {
        framePartial = Math.max(0, Math.min(1, partial));
        frameEye = getPosition(framePartial);
    }

    public void endFrame() {
        frameEye = null;
    }

    @Override
    public boolean isInsideOfMaterial(Material material) {
        if (frameEye == null || checkingMedium || (material != Material.water && material != Material.lava))
            return super.isInsideOfMaterial(material);
        checkingMedium = true;
        try {
            return ActiveRenderInfo.getBlockAtEntityViewpoint(worldObj, this, framePartial)
                            .getMaterial()
                    == material;
        } finally {
            checkingMedium = false;
        }
    }

    public FreecamEntity(World world) {
        super(world);
        noClip = true;
        isImmuneToFire = true;
        ignoreFrustumCheck = true;

        // MC setupCameraTransform adds yOffset to the eye position. Setting 1.62 aligns
        // the rendered camera with raycastFromMouse which uses entity.posY + getEyeHeight().
        yOffset = 1.62F;
        posY = -1.62F;
    }

    /**
     * Fog colour and FOV sample the previous near plane, whereas fog density uses the new one.
     * The editor eye is already at the camera point. Use it for all three block lookups.
     * The Object signature also works before LaunchWrapper remaps Minecraft class names.
     */
    public static Object mediumSample(Object projected, Object view, float partial) {
        if (!(view instanceof FreecamEntity camera)) return projected;
        var eye = camera.frameEye;
        // Vec3 is mutable. A render pass must not move the sample used by a later fog or FOV query.
        return eye == null ? camera.getPosition(partial) : Vec3.createVectorHelper(eye.xCoord, eye.yCoord, eye.zCoord);
    }

    // Entity is positioned at the exact camera point; adding eye height would double-offset it.
    @Override
    public float getEyeHeight() {
        return 0F;
    }

    @Override
    public boolean isEntityAlive() {
        return true;
    }

    @Override
    public void readEntityFromNBT(NBTTagCompound nbt) {}

    @Override
    public void writeEntityToNBT(NBTTagCompound nbt) {}

    @Override
    public void onUpdate() {}

    // EntityLivingBase requires these abstract methods.
    @Override
    public int getTotalArmorValue() {
        return 0;
    }

    @Override
    public ItemStack[] getLastActiveItems() {
        return new ItemStack[0];
    }

    @Override
    public void setCurrentItemOrArmor(int slot, ItemStack stack) {}

    @Override
    public ItemStack getEquipmentInSlot(int slot) {
        return null;
    }

    @Override
    public ItemStack getHeldItem() {
        return null;
    }

    // Prevent the renderer from treating the camera as inside an opaque block, which causes a black screen.
    @Override
    public boolean isEntityInsideOpaqueBlock() {
        return false;
    }
}
