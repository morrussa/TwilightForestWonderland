package dev.twilightwonderland.client.armor;

import dev.twilightwonderland.item.NagaArmorItem;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

public final class NagaArmorRenderer extends GeoArmorRenderer<NagaArmorItem> {
    public NagaArmorRenderer() {
        super(new NagaArmorModel());
    }
}
