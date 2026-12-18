package dev.iconfigly.spring;

import dev.iconfigly.client.IconfiglyClient;
import dev.iconfigly.client.RuntimeBundle;
import java.util.Locale;
import java.util.Map;
import org.springframework.core.env.EnumerablePropertySource;

public class IconfiglyPropertySource extends EnumerablePropertySource<IconfiglyClient> {

    public static final String PROPERTY_SOURCE_NAME = "iconfiglyPropertySource";

    public IconfiglyPropertySource(String name, IconfiglyClient source) {
        super(name, source);
    }

    public IconfiglyPropertySource(IconfiglyClient source) {
        super(PROPERTY_SOURCE_NAME, source);
    }

    @Override
    public Object getProperty(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        RuntimeBundle bundle = getSource().getBundle();
        if (bundle == null) {
            return null;
        }
        Map<String, String> flatEnv = bundle.flatEnv();
        if (flatEnv.containsKey(name)) {
            return flatEnv.get(name);
        }
        String normalized = normalizeKey(name);
        if (flatEnv.containsKey(normalized)) {
            return flatEnv.get(normalized);
        }
        return null;
    }

    @Override
    public String[] getPropertyNames() {
        RuntimeBundle bundle = getSource().getBundle();
        if (bundle == null || bundle.flatEnv().isEmpty()) {
            return new String[0];
        }
        return bundle.flatEnv().keySet().toArray(String[]::new);
    }

    public static String normalizeKey(String name) {
        if (name == null || name.isBlank()) {
            return "";
        }
        return name.trim()
                .replace('.', '_')
                .replace('-', '_')
                .toUpperCase(Locale.ROOT);
    }
}
