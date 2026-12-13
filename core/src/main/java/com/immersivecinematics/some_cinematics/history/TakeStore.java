package com.immersivecinematics.some_cinematics.history;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.LongSerializationPolicy;
import com.immersivecinematics.some_cinematics.generation.Take;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TakeStore {
    private static final Gson GSON = new GsonBuilder().setLongSerializationPolicy(LongSerializationPolicy.STRING).create();
    private static final int FORMAT = 1;
    private static final int MAX_RECORDS = 48;
    private static final long MAX_BYTES = 12L * 1024L * 1024L;
    private static final String SESSION_PATTERN = "[A-Za-z0-9][A-Za-z0-9_-]{0,63}";
    private static final Pattern SESSION = Pattern.compile(SESSION_PATTERN);
    private static final Pattern RECORD = Pattern.compile(
            "v1~(\\d+)~([01])~(" + SESSION_PATTERN + ")~(\\d+)\\.json");
    private final Path root;

    public TakeStore(Path root) {
        this.root = root;
    }
    public record Entry(String session, long created, double progress, boolean favorite, Take take,
                        String worldName, Long gameTime, String outcome) {
        public Entry(String session, long created, double progress, boolean favorite, Take take) {
            this(session, created, progress, favorite, take, null, null, null);
        }

        public Entry withFavorite(boolean value) {
            return new Entry(session, created, progress, value, take, worldName, gameTime, outcome);
        }

        public Entry finish(double seconds, boolean completed) {
            return new Entry(session, created, seconds, favorite, take, worldName, gameTime,
                    completed ? "complete" : "interrupted");
        }
    }
    private record Stored(int format, Entry entry) {
    }
    private record FileInfo(Path path, long created, boolean favorite, String session, int segment) {
    }
    public void put(Entry entry) throws IOException {
        requireValid(entry);
        Path history = worldFolder(entry);
        Files.createDirectories(history);
        List<FileInfo> existing = sessionFiles(entry);
        int segment = entry.take().request().segment();
        Path target = history.resolve(recordName(entry));
        Path temp = Files.createTempFile(history, ".take-", ".tmp");
        try {
            try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                GSON.toJson(new Stored(FORMAT, entry), writer);
            }
            move(temp, target);
        } catch (IOException | RuntimeException exception) {
            try { Files.deleteIfExists(temp); } catch (IOException ignored) { }
            throw exception;
        }
        for (FileInfo info : existing) {
            if (info.session().equals(entry.session()) && info.segment() == segment
                    && !info.path().equals(target)) {
                Files.deleteIfExists(info.path());
            }
        }
        prune(history);
    }
    public List<Entry> list() throws IOException {
        Path history = root.resolve("history");
        List<FileInfo> files = scan(history);
        if (Files.isDirectory(history)) {
            try (var dirs = Files.newDirectoryStream(history, "world-*")) {
                for (Path dir : dirs) {
                    if (Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) files.addAll(scan(dir));
                }
            }
        }
        files.sort(Comparator.comparingLong(FileInfo::created).reversed()
                .thenComparing(FileInfo::session)
                .thenComparing(Comparator.comparingInt(FileInfo::segment).reversed()));
        List<Entry> entries = new ArrayList<>();
        for (FileInfo info : files) {
            Entry entry = read(info.path());
            if (valid(entry) && entry.session().equals(info.session())
                    && entry.take().request().segment() == info.segment()) {
                entries.add(entry);
            }
        }
        return entries;
    }
    public void delete(Entry entry) throws IOException {
        requireValid(entry);
        int segment = entry.take().request().segment();
        for (FileInfo info : sessionFiles(entry)) {
            if (info.session().equals(entry.session()) && info.segment() == segment) {
                Files.deleteIfExists(info.path());
            }
        }
    }
    public Path export(Entry entry, boolean wholeSession) throws IOException {
        requireValid(entry);
        Path exports = root.resolve("exports");
        Files.createDirectories(exports);
        long seed = entry.take().request().intent().seed();
        int segment = entry.take().request().segment();
        if (!wholeSession) {
            Path file = unique(exports, scriptName(seed, entry.session(), segment), ".json");
            writeNew(file, entry.take().json());
            return file;
        }
        TreeMap<Integer, Entry> segments = new TreeMap<>();
        List<FileInfo> files = sessionFiles(entry);
        files.sort(Comparator.comparingLong(FileInfo::created));
        for (FileInfo info : files) {
            if (!info.session().equals(entry.session())) continue;
            Entry stored = read(info.path());
            if (valid(stored) && stored.session().equals(info.session()) && stored.take().request().segment() == info.segment()) {
                segments.put(info.segment(), stored);
            }
        }
        if (segments.isEmpty()) throw new IOException("no retained segments for session");
        Path directory = Files.createDirectory(unique(exports, "sc-" + seed + "-" + entry.session(), ""));
        JsonArray present = new JsonArray();
        JsonArray missing = new JsonArray();
        int expected = 1;
        for (var pair : segments.entrySet()) {
            int number = pair.getKey();
            Entry stored = pair.getValue();
            if (expected < number) missing.add(expected == number - 1 ? Integer.toString(expected) : expected + "-" + (number - 1));
            expected = number + 1;
            String name = scriptName(stored.take().request().intent().seed(), stored.session(), number);
            writeNew(directory.resolve(name), stored.take().json());
            JsonObject item = new JsonObject();
            item.addProperty("segment", number);
            item.addProperty("file", name);
            present.add(item);
        }
        JsonObject manifest = new JsonObject();
        manifest.addProperty("formatVersion", FORMAT);
        manifest.addProperty("session", entry.session());
        manifest.addProperty("seed", Long.toString(seed));
        manifest.add("segments", present);
        manifest.add("missing", missing);
        Files.writeString(directory.resolve("manifest.json"), GSON.toJson(manifest),
                StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        return directory;
    }
    private Path worldFolder(Entry entry) {
        String key = entry.take().request().world();
        return root.resolve("history").resolve("world-" + java.util.UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)));
    }

    private List<FileInfo> sessionFiles(Entry entry) throws IOException {
        List<FileInfo> files = scan(worldFolder(entry));
        files.addAll(scan(root.resolve("history")));
        return files;
    }

    private static void prune(Path history) throws IOException {
        List<FileInfo> kept = scan(history).stream().filter(info -> !info.favorite())
                .sorted(Comparator.comparingLong(FileInfo::created)
                        .thenComparing(FileInfo::session).thenComparingInt(FileInfo::segment))
                .toList();
        long bytes = 0L;
        for (FileInfo info : kept) bytes += Files.size(info.path());
        int index = 0;
        while (index < kept.size() && (kept.size() - index > MAX_RECORDS || bytes > MAX_BYTES)) {
            FileInfo info = kept.get(index++);
            long size = Files.size(info.path());
            if (Files.deleteIfExists(info.path())) {
                bytes -= size;
            }
        }
    }
    private static List<FileInfo> scan(Path history) throws IOException {
        List<FileInfo> files = new ArrayList<>();
        if (!Files.isDirectory(history)) return files;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(history)) {
            for (Path path : stream) {
                FileInfo info = parse(path);
                if (info != null) files.add(info);
            }
        }
        return files;
    }
    private static FileInfo parse(Path path) {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return null;
        Matcher matcher = RECORD.matcher(path.getFileName().toString());
        if (!matcher.matches()) return null;
        try {
            return new FileInfo(path, Long.parseLong(matcher.group(1)), matcher.group(2).equals("1"),
                    matcher.group(3), Integer.parseInt(matcher.group(4)));
        } catch (NumberFormatException exception) {
            return null;
        }
    }
    private static Entry read(Path path) {
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            Stored stored = GSON.fromJson(reader, Stored.class);
            return stored != null && stored.format() == FORMAT ? stored.entry() : null;
        } catch (Exception exception) {
            return null;
        }
    }
    private static boolean valid(Entry entry) {
        return entry != null && entry.created() >= 0 && entry.session() != null
                && SESSION.matcher(entry.session()).matches()
                && entry.take() != null && entry.take().request() != null
                && entry.take().request().intent() != null
                && entry.take().request().world() != null && entry.take().request().dimension() != null
                && entry.take().request().segment() >= 1 && entry.take().json() != null
                && entry.take().scriptId() != null && !entry.take().shots().isEmpty()
                && entry.take().shots().stream().allMatch(shot -> shot.id() != null && shot.duration() > 0 && shot.frames().size() >= 2);
    }
    private static void requireValid(Entry entry) {
        if (!valid(entry)) throw new IllegalArgumentException("invalid take entry");
    }
    private static String recordName(Entry entry) {
        return "v1~" + entry.created() + "~" + (entry.favorite() ? "1" : "0") + "~"
                + entry.session() + "~" + entry.take().request().segment() + ".json";
    }
    private static String scriptName(long seed, String session, int segment) {
        return "sc-" + Long.toString(seed) + "-" + session + "-" + segment + ".json";
    }
    private static Path unique(Path directory, String name, String extension) {
        Path file = directory.resolve(name);
        String stem = name.substring(0, name.length() - extension.length());
        for (int suffix = 2; Files.exists(file, LinkOption.NOFOLLOW_LINKS); suffix++) {
            file = directory.resolve(stem + "-" + suffix + extension);
        }
        return file;
    }
    private static void writeNew(Path path, String content) throws IOException {
        Files.writeString(path, content, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    }
    private static void move(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
