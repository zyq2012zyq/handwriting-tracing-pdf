package tracing;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/** A small editable project file containing settings and text, never font or PDF bytes. */
public final class ProjectFile {
    private static final String FORMAT = "handwriting-tracing-project-v1";

    private ProjectFile() { }

    public static void save(Path destination, Map<String, String> values) throws IOException {
        Path absolute = destination.toAbsolutePath();
        Path parent = absolute.getParent();
        if (parent != null) Files.createDirectories(parent);
        Path temporary = Files.createTempFile(parent, ".tracing-project-", ".tmp");
        try {
            Properties properties = new Properties();
            properties.setProperty("format", FORMAT);
            values.forEach((key, value) -> properties.setProperty(key, value == null ? "" : value));
            try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                properties.store(writer, "Handwriting Tracing project");
            }
            replace(temporary, absolute);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public static Map<String, String> load(Path file) throws IOException {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        if (!FORMAT.equals(properties.getProperty("format"))) {
            throw new IllegalArgumentException("不是受支持的手写拓印项目文件。");
        }
        Map<String, String> values = new LinkedHashMap<>();
        for (String key : properties.stringPropertyNames()) {
            if (!key.equals("format")) values.put(key, properties.getProperty(key));
        }
        return values;
    }

    static void replace(Path source, Path destination) throws IOException {
        try {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
