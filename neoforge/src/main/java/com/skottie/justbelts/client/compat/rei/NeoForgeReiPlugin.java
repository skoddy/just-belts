package com.skottie.justbelts.client.compat.rei;

import me.shedaniel.rei.forge.REIPluginClient;

/** REI finds plugins on NeoForge by this annotation, which its Fabric version does not have. */
@REIPluginClient
public final class NeoForgeReiPlugin extends JustBeltsReiPlugin {
}
