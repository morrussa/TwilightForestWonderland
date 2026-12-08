package dev.twilightwonderland.client.armor;

import dev.twilightwonderland.item.AliceArmorItem;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

public final class AliceArmorRenderer extends GeoArmorRenderer<AliceArmorItem> {
    public AliceArmorRenderer() {
        super(new AliceArmorModel());
    }
}
