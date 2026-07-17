package com.creatoreskim.mcai.client;

import com.creatoreskim.mcai.McAiMod;
import com.creatoreskim.mcai.entity.WorkerEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.List;

public class ButterbotRenderer extends EntityRenderer<WorkerEntity> {

    public static final ResourceLocation MODEL_LOCATION =
            new ResourceLocation(McAiMod.MOD_ID, "entity/butterbot");

    public ButterbotRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.5F;
    }

    @Override
    public void render(WorkerEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();

        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));

        BakedModel model = Minecraft.getInstance().getModelManager().getModel(MODEL_LOCATION);
        VertexConsumer consumer = buffer.getBuffer(Sheets.cutoutBlockSheet());

        Minecraft.getInstance().getItemRenderer().renderModelLists(
                model, ItemStack.EMPTY, packedLight, OverlayTexture.NO_OVERLAY, poseStack, consumer);

        poseStack.popPose();

        double distanceSq = this.entityRenderDispatcher.distanceToSqr(entity);

        if (distanceSq < 1024.0D) {
            renderNameAndFuel(entity, poseStack, buffer, packedLight);

            String speech = entity.getSpeech();
            if (!speech.isEmpty()) {
                renderSpeechBubble(entity, speech, poseStack, buffer, packedLight);
            }
        }

        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    @Override
    protected boolean shouldShowName(WorkerEntity entity) {
        return false;
    }

    private void renderNameAndFuel(WorkerEntity entity, PoseStack poseStack,
                                   MultiBufferSource buffer, int packedLight) {
        int fuel = entity.getFuelTicks();
        String fuelText;
        int fuelColor;

        if (fuel <= 0) {
            fuelText = "NO FUEL";
            fuelColor = 0xFF5555;
        } else {
            fuelText = "⚡" + (fuel / 1200) + ":" + String.format("%02d", (fuel / 20) % 60);
            fuelColor = fuel < 20 * 30 ? 0xFFFF55 : 0x55FF55;
        }

        Font font = this.getFont();
        String name = entity.getName().getString() + "  ";
        float totalWidth = font.width(name) + font.width(fuelText);

        poseStack.pushPose();
        poseStack.translate(0.0D, entity.getBbHeight() + 0.45D, 0.0D);
        poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
        poseStack.scale(-0.02F, -0.02F, 0.02F);

        Matrix4f matrix = poseStack.last().pose();
        float x = -totalWidth / 2.0F;
        int background = 0x40000000;

        font.drawInBatch(name, x, 0, 0xFFFFFF, false, matrix, buffer,
                Font.DisplayMode.SEE_THROUGH, background, packedLight);
        font.drawInBatch(fuelText, x + font.width(name), 0, fuelColor, false, matrix, buffer,
                Font.DisplayMode.SEE_THROUGH, background, packedLight);
        font.drawInBatch(name, x, 0, 0xFFFFFF, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, packedLight);
        font.drawInBatch(fuelText, x + font.width(name), 0, fuelColor, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, packedLight);

        poseStack.popPose();
    }

    private void renderSpeechBubble(WorkerEntity entity, String speech, PoseStack poseStack,
                                    MultiBufferSource buffer, int packedLight) {
        Font font = this.getFont();
        List<FormattedCharSequence> lines = font.split(FormattedText.of(speech), 120);

        poseStack.pushPose();
        poseStack.translate(0.0D, entity.getBbHeight() + 0.85D, 0.0D);
        poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
        poseStack.scale(-0.025F, -0.025F, 0.025F);

        Matrix4f matrix = poseStack.last().pose();
        int lineHeight = 10;
        int totalHeight = lines.size() * lineHeight;
        int background = 0x60000000;

        int y = -totalHeight;
        for (FormattedCharSequence line : lines) {
            float x = -font.width(line) / 2.0F;
            font.drawInBatch(line, x, y, 0x20FFFFFF, false, matrix, buffer,
                    Font.DisplayMode.SEE_THROUGH, background, packedLight);
            font.drawInBatch(line, x, y, 0xFFFFFF, false, matrix, buffer,
                    Font.DisplayMode.NORMAL, 0, packedLight);
            y += lineHeight;
        }

        poseStack.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(WorkerEntity entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
