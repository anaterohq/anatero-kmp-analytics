config.plugins.push({
    apply(compiler) {
        const { Compilation, sources } = compiler.webpack;
        compiler.hooks.compilation.tap("ImportMetaInClassicScript", (compilation) => {
            compilation.hooks.processAssets.tap(
                { name: "ImportMetaInClassicScript", stage: Compilation.PROCESS_ASSETS_STAGE_OPTIMIZE },
                (assets) => {
                    for (const name of Object.keys(assets)) {
                        if (!name.endsWith(".js")) continue;
                        const text = assets[name].source().toString();
                        if (!text.includes("import.meta")) continue;
                        compilation.updateAsset(name, new sources.RawSource(text.replace(/import\.meta/g, "({ url: self.location.href })")));
                    }
                },
            );
        });
    },
});
