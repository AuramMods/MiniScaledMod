package qouteall.mini_scaled.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.RenderTypeHelper;
import net.minecraftforge.client.model.BakedModelWrapper;
import qouteall.mini_scaled.BoxPreview;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

final class MiniatureItem extends BakedModelWrapper<BakedModel> {
    private final ItemOverrides overrides;

    MiniatureItem(BakedModel blank, Function<BoxPreview, BakedModel> modelFor) {
        super(blank);
        overrides = new ItemOverrides() {
            @Override
            public BakedModel resolve(BakedModel model, ItemStack stack, ClientLevel level, LivingEntity holder, int seed) {
                var preview = SceneClient.item(stack);
                return preview == null ? blank.getOverrides().resolve(blank, stack, level, holder, seed) : modelFor.apply(preview);
            }
        };
    }

    @Override
    public ItemOverrides getOverrides() { return overrides; }

    static BakedModel volume(BakedModel cube, MiniatureModel.Mesh mesh) {
        List<BakedModel> passes = new ArrayList<>();
        for (var layer : mesh.types()) {
            var quads = mesh.layers().get(layer);
            passes.add(new BakedModelWrapper<>(cube) {
                @Override
                public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random) {
                    return face == null ? quads : List.of();
                }

                @Override
                public List<RenderType> getRenderTypes(ItemStack stack, boolean cull) {
                    return List.of(RenderTypeHelper.getEntityRenderType(layer, cull));
                }
            });
        }
        return new BakedModelWrapper<>(cube) {
            @Override
            public BakedModel applyTransform(ItemDisplayContext context, PoseStack pose, boolean left) {
                if (context.firstPerson()) {
                    pose.translate(left ? .08 : -.08, .26, -.08);
                    pose.scale(.65f, .65f, .65f);
                    pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(18));
                }
                cube.applyTransform(context, pose, left);
                return this;
            }

            @Override
            public List<BakedModel> getRenderPasses(ItemStack stack, boolean cull) { return passes; }
        };
    }
}
