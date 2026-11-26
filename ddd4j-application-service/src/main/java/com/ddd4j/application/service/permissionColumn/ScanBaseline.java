package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnNewFieldUnconfirmedException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

@Slf4j
@Component
public class ScanBaseline {

    public static final String BASELINE_CACHE_KEY = "col:baseline:v1";

    private final AtomicReference<ScanResult> snapshot = new AtomicReference<>(ScanResult.empty());

    public ScanResult current() {
        return snapshot.get();
    }

    void publish(ScanResult result) {
        if (result != null) {
            snapshot.set(result);
        }
    }

    public Set<String> knownClassNames() {
        return current().classesByName().keySet();
    }

    public boolean isKnown(String className) {
        return className != null && current().classesByName().containsKey(className.trim());
    }

    public Optional<ScannedClass> scanned(String className) {
        return className == null ? Optional.empty()
                : Optional.ofNullable(current().classesByName().get(className.trim()));
    }

    public Optional<ScannedClass> scanned(Class<?> type) {
        return type == null ? Optional.empty() : scanned(type.getName());
    }

    public Set<String> fieldNames(Class<?> type) {
        return scanned(type).map(ScannedClass::fieldNamesAsSet).orElse(Set.of());
    }

    public Set<String> lockedFields(Class<?> type) {
        return scanned(type).map(scanned -> {
            Set<String> locked = new LinkedHashSet<>(scanned.structFields());
            locked.addAll(scanned.requiredFields());
            return Collections.unmodifiableSet(locked);
        }).orElse(Set.of());
    }

    public Set<String> pagePaths() {
        return current().classesByPage().keySet();
    }

    public Set<String> classNamesOfPage(String pagePath) {
        return pagePath == null ? Set.of()
                : current().classesByPage().getOrDefault(pagePath.trim(), Set.of());
    }

    public Set<String> pagePathsOf(String className) {
        return scanned(className).map(ScannedClass::pagePaths).orElse(Set.of());
    }

    public Set<String> findStaleClasses(java.util.Collection<String> actualTargetClasses) {
        if (actualTargetClasses == null || actualTargetClasses.isEmpty()) {
            return Set.of();
        }
        Set<String> known = knownClassNames();
        return actualTargetClasses.stream()
                .filter(tc -> tc != null && !known.contains(tc))
                .collect(java.util.stream.Collectors.toSet());
    }

    public Set<String> viewClassNamesForPath(String requestPath) {
        if (requestPath == null || requestPath.isBlank()) {
            return Set.of();
        }
        String path = requestPath.trim();
        ScanResult snapshot = current();
        String best = null;
        for (String page : snapshot.classesByPage().keySet()) {
            if (page.isEmpty() || !path.startsWith(page)) {
                continue;
            }
            if (best == null || page.length() > best.length()) {
                best = page;
            }
        }
        if (best == null) {
            return Set.of();
        }
        Set<String> views = new LinkedHashSet<>();
        for (String className : snapshot.classesByPage().get(best)) {
            ScannedClass scanned = snapshot.classesByName().get(className);
            if (scanned != null && scanned.source() == ScannedClass.Source.VIEW) {
                views.add(className);
            }
        }
        return views;
    }

    public void requireConfirmed(Class<?> type, String field) {
        Optional<ScannedClass> scanned = scanned(type);
        if (scanned.isEmpty() || field == null || field.isBlank()) {
            return;
        }
        if (!scanned.get().hasField(field)) {
            throw new PermissionColumnNewFieldUnconfirmedException(field, scanned.get().className());
        }
    }

    public record ScanResult(Map<String, ScannedClass> classesByName,
                             Map<String, Set<String>> classesByPage,
                             long scannedAtEpochMillis,
                             long costMillis) {

        public ScanResult {
            classesByName = classesByName == null
                    ? Map.of()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(classesByName));
            Map<String, Set<String>> pages = new LinkedHashMap<>();
            if (classesByPage != null) {
                classesByPage.forEach((page, names) ->
                        pages.put(page, ScannedClass.sorted(new LinkedHashSet<>(names))));
            }
            classesByPage = Collections.unmodifiableMap(pages);
        }

        public static ScanResult empty() {
            return new ScanResult(Map.of(), Map.of(), 0L, 0L);
        }

        public boolean isEmpty() {
            return classesByName.isEmpty();
        }

        public int viewCount() {
            return countBySource(ScannedClass.Source.VIEW);
        }

        public int commandCount() {
            return countBySource(ScannedClass.Source.COMMAND);
        }

        private int countBySource(ScannedClass.Source source) {
            return (int) classesByName.values().stream().filter(item -> item.source() == source).count();
        }

        public List<ScannedClass> sortedClasses() {
            return classesByName.values().stream()
                    .sorted((a, b) -> a.className().compareTo(b.className()))
                    .toList();
        }
    }
}
