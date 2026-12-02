package com.mangi.taotaosign.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

final class GlobalSettingsFile {
    private GlobalSettingsFile() {}

    static void replace(Path configDirectory, byte[] defaults) throws IOException {
        Files.createDirectories(configDirectory);
        Path temporary = Files.createTempFile(configDirectory, ".global-reset-", ".tmp");
        try {
            Files.write(temporary, defaults);
            Files.move(temporary, configDirectory.resolve("config_v2.json"),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
