package com.carddemo.loader;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for optional startup data loading via {@link CardDemoLoaderRunner}.
 * Disabled by default ({@code carddemo.loader.enabled=false}).
 */
@ConfigurationProperties(prefix = "carddemo.loader")
public class CardDemoLoaderProperties {

    private boolean enabled = false;
    private DataFormat format = DataFormat.EBCDIC;
    private String repoRoot;
    private boolean cleanBeforeLoad = false;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public DataFormat getFormat() {
        return format;
    }

    public void setFormat(DataFormat format) {
        this.format = format;
    }

    public String getRepoRoot() {
        return repoRoot;
    }

    public void setRepoRoot(String repoRoot) {
        this.repoRoot = repoRoot;
    }

    public boolean isCleanBeforeLoad() {
        return cleanBeforeLoad;
    }

    public void setCleanBeforeLoad(boolean cleanBeforeLoad) {
        this.cleanBeforeLoad = cleanBeforeLoad;
    }
}
