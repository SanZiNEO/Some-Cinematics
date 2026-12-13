package com.immersivecinematics.some_cinematics.generation;

import com.immersivecinematics.some_cinematics.analysis.Terrain;
import com.immersivecinematics.some_cinematics.analysis.Waterways;
import com.immersivecinematics.some_cinematics.api.CaptureMode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import java.util.SplittableRandom;
import java.util.function.DoubleFunction;

public final class Director {
    record Point(double x, double y, double z) {
        Point mix(Point end, double weight) {
            return new Point(x + (end.x - x) * weight, y + (end.y - y) * weight, z + (end.z - z) * weight);
        }

        Point offset(double bearing, double distance, double lift) {
            return new Point(x - Math.sin(bearing) * distance, y + lift, z + Math.cos(bearing) * distance);
        }

        Point lift(double height) { return new Point(x, y + height, z); }
        double angle(Point other) { return Math.atan2(x - other.x, other.z - z); }
        double distance(Point other) { return Math.hypot(Math.hypot(x - other.x, z - other.z), y - other.y); }
    }

    record View(Point eye, Point focus, double fov, double roll) {}
    record Candidate(String family, String place, CaptureMode category, String label, double score,
                     DoubleFunction<View> path) {
        boolean water() { return category == CaptureMode.RIVER || category == CaptureMode.SHORE || category == CaptureMode.LAKE; }
        boolean matches(CaptureMode filter) {
            return category == filter || filter == CaptureMode.WATER && water()
                    || filter == CaptureMode.BIOME && category == CaptureMode.EDGE;
        }
    }

    public static final class NoSubject extends RuntimeException {
        public NoSubject(CaptureMode mode) { super(mode.name()); }
    }

    private static final double RIGHT = Math.PI / 2;
    private final CaptureRequest request;
    private final CaptureMode mode;
    private final Terrain terrain;
    private final long segmentSeed;
    private final double bearing;
    private final Point player;
    private final boolean still;
    private final int direction;
    private final List<Candidate> candidates = new ArrayList<>();
    private final List<Shot> shots = new ArrayList<>();
    private final List<String> recent;
    private final Set<String> shown = new HashSet<>();
    private final Map<String, String> labels;
    private CaptureRequest.Motion incoming;

    private Director(CaptureRequest request, Terrain terrain, Map<String, String> labels) {
        this.request = request;
        this.mode = request.intent().mode();
        this.terrain = terrain;
        this.labels = labels;
        this.still = request.reducedMotion();
        this.bearing = Math.toRadians(request.yaw());
        this.player = new Point(request.x(), request.y() + request.eyeHeight() * 0.82, request.z());
        long place = mix(request.dimension().hashCode() ^ Math.round(request.x() * 16))
                ^ mix(Math.round(request.z() * 16) * 31 + Math.round(request.y() * 16));
        this.segmentSeed = mix(request.intent().seed() ^ place ^ mix(request.segment()) ^ mode.name().hashCode());
        this.recent = new ArrayList<>(List.of(request.previous().split(",")));
        this.incoming = request.entrance();
        this.direction = request.previous().endsWith("_l") ? -1 : request.previous().endsWith("_r") ? 1
                : random("direction").nextBoolean() ? 1 : -1;
    }

    private static long mix(long value) {
        value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
        value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
        return value ^ (value >>> 31);
    }

    private SplittableRandom random(String domain) {
        return new SplittableRandom(mix(segmentSeed ^ domain.hashCode()));
    }

    private static double ease(double progress) {
        double weight = Math.max(0, Math.min(1, progress));
        return weight * weight * (3 - 2 * weight);
    }

    public static Take generate(CaptureRequest request, Terrain terrain) {
        return generate(request, terrain, Map.of());
    }

    public static Take generate(CaptureRequest request, Terrain terrain, Map<String, String> labels) {
        return new Director(request, terrain, labels).compose();
    }

    private Take compose() {
        switch (mode) {
            case ENTITY, RIDE, GROUP, DUEL -> filmSubject(request.subject());
            case DREAM, RESPAWN, SLEEP -> returnToPlayer(mode == CaptureMode.DREAM ? 3.5 : 1.4);
            default -> {
                scout();
                switch (mode) {
                    case DIMENSION_INTRO -> {
                        introduction();
                        returnToPlayer(2.75);
                    }
                    case WORLD_INTRO, TRAVEL -> {
                        select(false, option -> true, mode == CaptureMode.TRAVEL ? 3.5 : 5.75);
                        returnToPlayer(mode == CaptureMode.TRAVEL ? 2.25 : 3.75);
                    }
                    case TOUR -> {
                        for (int index = 0; index < 4; index++) {
                            if (!select(false, option -> option.category != CaptureMode.PORTRAIT && !shown.contains(option.place), 5.5 + index * 0.75)) break;
                        }
                        if (shots.isEmpty()) select(false, option -> true, 5.5);
                    }
                    case MANUAL, AFK, DEATH -> montage();
                    default -> preview();
                }
            }
        }
        String id = "sc_" + Long.toUnsignedString(segmentSeed, 36);
        String json = IcScriptWriter.write(id, "Some Cinematics · " + request.segment(), shots, request);
        return new Take(request, id, json, shots);
    }

    private void introduction() {
        select(false, option -> option.matches(CaptureMode.BIOME), 4.75);
        if (!select(false, option -> option.matches(CaptureMode.STRUCTURE), 4.5)) {
            select(false, option -> option.matches(CaptureMode.BUILDING), 4.5);
        }
        if (shots.size() < 2 && !select(false, option -> option.matches(CaptureMode.BIOME) && !shown.contains(option.place), 4.25)) {
            select(false, option -> !shown.contains(option.place) && option.category != CaptureMode.PORTRAIT, 4.25);
        }
        if (shots.isEmpty()) select(false, option -> true, 4.5);
    }

    private void preview() {
        for (int index = 0; index < 3; index++) {
            if (!select(mode == CaptureMode.PORTRAIT, option -> option.matches(mode) && !shown.contains(option.place), 5.75)) break;
        }
        if (shots.isEmpty()) throw new NoSubject(mode);
    }

    private void montage() {
        boolean idle = mode == CaptureMode.AFK;
        var rhythm = random("rhythm");
        int count = idle ? rhythm.nextInt(1, 4) : rhythm.nextInt(2, 4);
        double portraitChance = switch (request.preference()) {
            case PORTRAIT -> 0.8;
            case BALANCED -> 0.44;
            case SCENERY -> 0.12;
        };
        for (int index = 0; index < count; index++) {
            boolean portrait = rhythm.nextDouble() < portraitChance
                    || !idle && index == count - 1 && request.preference() != CaptureRequest.Preference.SCENERY
                    && shots.stream().noneMatch(shot -> shot.id().startsWith("portrait"));
            double seconds = count == 1 ? rhythm.nextDouble(10, 15) : idle ? rhythm.nextDouble(5.75, 9) : rhythm.nextDouble(3.5, 5.75);
            if (!select(portrait, option -> !shown.contains(option.place), Math.round(seconds * 4) / 4.0)) break;
        }
    }

    private boolean select(boolean portrait, Predicate<Candidate> accepts, double duration) {
        var families = new LinkedHashMap<CaptureMode, Candidate>();
        for (Candidate option : candidates) {
            if (!accepts.test(option)) continue;
            Candidate current = families.get(option.category);
            if (current == null || rank(option) > rank(current)) families.put(option.category, option);
        }
        if (families.isEmpty()) return false;
        Candidate chosen = families.values().stream().max(Comparator.comparingDouble(option -> {
            double bonus = (option.category == CaptureMode.PORTRAIT) == portrait ? 2.1 : 0;
            if (incoming != null) {
                var first = sample(option.path, 0, duration, request.yaw());
                var second = sample(option.path, 0.2 / duration, duration, first.yaw());
                bonus -= incoming.mismatch(CaptureRequest.Motion.between(first, second));
            }
            String theme = option.water() ? "water" : option.category.name();
            return rank(option) + bonus + random("theme" + shots.size() + theme).nextDouble(1.45);
        })).orElseThrow();
        shown.add(chosen.place);
        film(chosen.family + "_" + chosen.place, duration, chosen.path, chosen.label);
        return true;
    }

    private double rank(Candidate option) {
        double score = option.score + random("take" + shots.size() + option.family + option.place).nextDouble(0.55);
        for (int index = Math.max(0, recent.size() - 6); index < recent.size(); index++) {
            String past = recent.get(index);
            double weight = 1.0 / (recent.size() - index);
            if (past.startsWith(option.family + "_")) score -= 3.4 * weight;
            if (past.contains("_" + option.place + "_")) score -= 4 * weight;
            if (option.water() && (past.startsWith("river") || past.startsWith("lake") || past.startsWith("shore"))) score -= 1.5 * weight;
        }
        return score;
    }

    private Terrain.Column column(Point point) {
        return terrain.at((int) Math.floor(point.x), (int) Math.floor(point.z));
    }

    private void scout() {
        Terrain.Column home = column(player);
        boolean enclosed = home != null && !home.sky() && (home.ceiling() < request.y() + 14 || home.surface() > request.y() + 16);
        for (int sector = 0; sector < 24; sector++) {
            double angle = bearing + sector * Math.PI / 12;
            for (double radius : new double[]{2.25, 4, 8, terrain.radius() * 0.42, terrain.radius() * 0.77}) {
                Point spot = player.offset(angle, radius, 0);
                Terrain.Column ground = column(spot);
                if (ground == null) continue;
                String place = "s" + (sector / 3) + "d" + (int) radius;
                double score = random("site" + sector + radius).nextDouble(0.65);
                if (radius <= 8 && ground.ceiling() - ground.floor() >= 2 && Math.abs(ground.floor() - request.y()) <= radius
                        && (!enclosed || !ground.sky()) && openLine(angle, radius)) {
                    portrait(place, angle, radius, ground, score + 0.42 * Math.cos(angle - bearing));
                }
                if (radius >= 8 && !enclosed && Math.abs(ground.canopy() - player.y) < terrain.radius() * 0.82) {
                    landscape(place, angle, radius, ground, score);
                } else if (enclosed && radius <= 8 && openLine(angle, radius)) {
                    Point eye = player.offset(angle, 0.6, 0);
                    add("interior", place, false, score + radius * 0.1, progress -> new View(eye,
                            eye.offset(angle + direction * (progress - 0.5) * (still ? 0.08 : 0.55), radius, 0), 64 - 3 * progress, 0));
                }
            }
        }
        if (!enclosed) for (var route : Waterways.find(terrain)) water(route);
        new LandmarkCameras(terrain, player, labels, request, direction, segmentSeed).collect(candidates, enclosed);
        if (request.subject() != null && (mode == CaptureMode.AFK || mode == CaptureMode.MANUAL)) {
            var subject = request.subject();
            Point center = new Point(subject.centerX(), subject.centerY(), subject.centerZ());
            double distance = Math.max(2.6, Math.max(subject.width(), subject.height()) * 1.8);
            double angle = subjectAngle(center, center.angle(player), distance);
            String place = "e" + Integer.toUnsignedString(subject.identity().hashCode(), 36);
            add("life", place, false, 1.1, progress -> new View(center.offset(angle, distance, 0.45)
                    .offset(angle + RIGHT * direction, (progress - 0.5) * (still ? 0.3 : 1.6), 0), center, 46, 0));
        }
        if (candidates.isEmpty()) add("hold", "home", false, 0, progress -> new View(player, player.offset(bearing, 5, 0), 65, 0));
    }

    private boolean openLine(double angle, double radius) {
        for (double distance = 0.75; distance <= radius; distance += 0.5) {
            var sample = column(player.offset(angle, distance, 0));
            if (sample == null || sample.floor() > player.y || sample.ceiling() <= player.y) return false;
        }
        return true;
    }

    private void add(String family, String place, boolean portrait, double score, DoubleFunction<View> path) {
        candidates.add(new Candidate(family, place, portrait ? CaptureMode.PORTRAIT : CaptureMode.TOUR, null, score, path));
    }

    private void portrait(String place, double angle, double radius, Terrain.Column ground, double score) {
        double lift = Math.min(ground.ceiling() - player.y - 0.35, Math.min(2.4, radius * 0.23));
        Point focus = player.lift(radius < 3 ? 0.12 : -0.28);
        double lens = radius < 3 ? 38 : radius <= 4 ? 43 : 54;
        add("portraitArc", place, true, score, progress -> {
            double orbit = direction * (progress - 0.5) * (still ? 0.09 : 0.68);
            return new View(focus.offset(angle + orbit, radius, lift), focus, lens, 0);
        });
        if (radius > 3 && !still) add("portraitDolly", place, true, score - 0.18, progress -> {
            double scale = 1.15 - 0.44 * progress;
            double fov = 2 * Math.toDegrees(Math.atan(Math.tan(Math.toRadians(lens / 2)) / scale));
            return new View(focus.offset(angle, radius * scale, lift * scale), focus, fov, 0);
        });
        if (radius <= 4) add("portraitLock", place, true, score - 0.34, progress ->
                new View(focus.offset(angle, radius, lift * 0.4), focus, lens - (still ? 2 : 9) * ease((progress - 0.24) / 0.76), 0));
    }

    private void landscape(String place, double angle, double radius, Terrain.Column ground, double score) {
        double top = Math.max(ground.canopy(), ground.water());
        double height = Math.max(player.y + 2, top + 3);
        Point start = player.offset(angle, radius, height - player.y);
        double side = angle + direction * RIGHT;
        double travel = still ? 1.25 : Math.min(9, radius * 0.55);
        Point away = start.offset(angle, 13, -2.5);
        boolean trees = ground.canopy() > ground.surface() + 2;
        add(trees ? "reveal" : "parallax", place, false, score + (trees ? 0.4 : 0), progress -> {
            double shift = (progress - 0.5) * travel;
            return new View(start.offset(side, shift, 0), away.offset(side, shift, 0), 57, 0);
        });
        if (radius > 10) {
            add("pan", place, false, score, progress -> new View(start,
                    start.offset(angle + Math.PI + direction * (progress - 0.5) * (still ? 0.15 : 1.18), 18, -4), 53, 0));
            add("tableau", place, false, score - 0.56, progress -> new View(start, player, 50, 0));
        }
    }

    private void water(Waterways.Route route) {
        var middle = route.points().get(route.points().size() / 2);
        String place = "w" + Math.abs((int) ((middle.x() - player.x + 120) / 8)) + "z" + Math.abs((int) ((middle.z() - player.z + 120) / 8));
        GlideRail rail = new GlideRail(route.points(), random("orientation" + place).nextBoolean());
        if (rail.length() < 5 || Math.abs(middle.y() - player.y) > terrain.radius() * 0.8) return;
        String kind = route.kind().name().toLowerCase(Locale.ROOT);
        double distance = Math.min(rail.length() * 0.78, still ? 6 : 23);
        double start = (rail.length() - distance) * random("offset" + place).nextDouble(0.12, 0.88);
        double fixed = rail.heading(start + distance / 2) + RIGHT * direction;
        double score = Math.min(0.85, rail.length() / 48) + random("water" + place).nextDouble(0.35);
        for (String movement : List.of("Glide", "Descend", "Reverse", "Bank")) {
            if (still && movement.equals("Descend")) continue;
            boolean side = movement.equals("Bank");
            boolean retreat = movement.equals("Reverse");
            boolean descend = movement.equals("Descend");
            double weight = score + (kind.equals("river") ? 0.12 : 0) + (descend ? 0.05 : 0);
            candidates.add(new Candidate(kind + movement, place, CaptureMode.valueOf(route.kind().name()), null, weight, progress -> {
                double position = start + distance * (retreat ? 1 - progress : progress);
                double lift = descend ? 8.5 * (1 - ease((progress + 0.09) / 0.72)) : 0;
                Point eye = rail.at(position).lift((side ? 2.3 : 1.52) + lift);
                double heading = side ? fixed : rail.heading(position);
                double bend = Math.IEEEremainder(rail.heading(position + 2) - rail.heading(position - 2), 2 * Math.PI);
                double bank = side || still ? 0 : Math.max(-3, Math.min(3, -bend * 5)) * (1 - ease((progress - 0.7) / 0.3));
                return new View(eye, eye.offset(heading, 12, -0.9 - lift * 0.7), side ? 51 : 63 + (still ? 0 : 4 * progress), bank);
            }));
        }
    }

    private void filmSubject(CaptureRequest.Subject subject) {
        Point center = new Point(subject.centerX(), subject.centerY(), subject.centerZ());
        double preferred = mode == CaptureMode.ENTITY || mode == CaptureMode.DUEL ? center.angle(player) : Math.toRadians(subject.yaw());
        double aspect = Math.max(0.45, request.aspect());
        double cropped = request.letterbox() ? Math.max(1, 2.12 / aspect) : 1;
        double span = Math.hypot(subject.width(), subject.depth());
        double extent = Math.max(subject.height() * cropped, span / aspect);
        double distance = Math.max(2.1, span * 0.5 + extent * 0.65 / Math.tan(Math.toRadians(25)));
        double angle = subjectAngle(center, preferred, distance);
        double side = angle + direction * RIGHT;
        if (mode == CaptureMode.DUEL && center.distance(player) > 2) {
            double axis = player.angle(center);
            double shoulder = axis + direction * RIGHT;
            Point from = player.offset(axis, -1.4, 0.32).offset(shoulder, 0.61, 0);
            Point reverse = center.offset(axis, 0.72 + span * 0.55, 0.3).offset(shoulder, 0.42 + span * 0.43, 0);
            film("shoulder_master", 3.5, progress -> new View(from, center, 63 - (still ? 2 : 11) * ease((progress - 0.37) / 0.63), 0));
            film("reverse_player", 2.75, progress -> new View(reverse, player, 52, 0));
        }
        film("subject_" + mode.name().toLowerCase(Locale.ROOT), mode == CaptureMode.RIDE ? 10 : 5, progress -> {
            double orbit = direction * (progress - 0.5) * (still ? 0.1 : 0.72);
            double lift = Math.min(4, distance * 0.18) * (mode == CaptureMode.DUEL ? 0.25 : 1);
            return new View(center.offset(angle + orbit, distance, lift), center, 50,
                    still || mode != CaptureMode.DUEL ? 0 : direction * 4.5 * (1 - ease(progress / 0.8)));
        });
        if (mode == CaptureMode.ENTITY || mode == CaptureMode.RIDE) {
            film("subject_detail", 4.5, progress -> {
                double rise = (ease((progress + 0.06) / 0.94) - 0.5) * subject.height() * (still ? 0.08 : 0.5);
                Point eye = center.offset(angle, distance * 0.8, rise).offset(side, (progress - 0.5) * span * (still ? 0.1 : 0.7), 0);
                return new View(eye, center.lift(rise), 39, 0);
            });
        }
    }

    private double subjectAngle(Point center, double preferred, double distance) {
        double best = preferred;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int index = 0; index < 16; index++) {
            double angle = preferred + index * Math.PI / 8;
            double score = 0.45 * Math.cos(angle - preferred) + random("subject" + index).nextDouble(0.42);
            for (double offset : new double[]{-0.36, 0, 0.36}) {
                for (int step = 1; step <= 5; step++) {
                    Point sample = center.offset(angle + offset, distance * step / 5, Math.min(4, distance * 0.18) * step / 5);
                    var ground = column(sample);
                    if (ground == null) score -= 1.2;
                    else if (ground.floor() + 0.2 >= sample.y || ground.ceiling() - 0.2 <= sample.y) score -= step == 5 ? 2 : 0.6;
                }
            }
            if (score > bestScore) {
                best = angle;
                bestScore = score;
            }
        }
        return best;
    }

    private void returnToPlayer(double duration) {
        Point end = new Point(request.x(), request.y() + request.eyeHeight(), request.z());
        var bed = request.subject();
        Point start = bed == null ? end.offset(bearing, still ? -1.4 : -4.2, still ? 0.35 : 1.7)
                : new Point(bed.centerX(), bed.centerY() + 1.35, bed.centerZ()).offset(bearing, -1.1, 0);
        double pitch = Math.toRadians(request.pitch());
        film("return_home", duration, progress -> {
            double settle = 1 - Math.pow(1 - progress, 2);
            Point eye = start.mix(end, settle);
            Point look = end.offset(bearing, Math.cos(pitch) * 8, -Math.sin(pitch) * 8);
            return new View(eye, player.mix(look, ease((progress + 0.14) / 0.94)), 59 + 11 * progress, 0);
        });
    }

    private static CameraFrame sample(DoubleFunction<View> path, double fraction, double duration, double previousYaw) {
        View view = path.apply(fraction);
        Point eye = view.eye, focus = view.focus;
        double yaw = previousYaw + Math.IEEEremainder(Math.toDegrees(eye.angle(focus)) - previousYaw, 360);
        double pitch = Math.toDegrees(Math.atan2(eye.y - focus.y, Math.hypot(eye.x - focus.x, eye.z - focus.z)));
        return new CameraFrame(duration * fraction, eye.x, eye.y, eye.z, yaw, pitch,
                view.roll, view.fov, focus.x, focus.y, focus.z);
    }

    private void film(String name, double duration, DoubleFunction<View> path) {
        film(name, duration, path, null);
    }

    private void film(String name, double duration, DoubleFunction<View> path, String caption) {
        int steps = (int) Math.ceil(duration * 5);
        List<CameraFrame> frames = new ArrayList<>(steps + 1);
        double previousYaw = request.yaw();
        for (int index = 0; index <= steps; index++) {
            CameraFrame frame = sample(path, (double) index / steps, duration, previousYaw);
            frames.add(frame);
            previousYaw = frame.yaw();
        }
        incoming = CaptureRequest.Motion.between(frames.get(steps - 1), frames.get(steps));
        String id = name + "_" + shots.size() + (direction > 0 ? "_r" : "_l");
        shots.add(new Shot(id, duration, frames, caption));
        recent.add(id);
    }
}
