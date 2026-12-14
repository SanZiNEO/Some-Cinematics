package com.immersivecinematics.some_cinematics.generation;

import com.immersivecinematics.some_cinematics.analysis.Terrain;
import com.immersivecinematics.some_cinematics.analysis.Location;
import com.immersivecinematics.some_cinematics.analysis.Tunnels;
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
    public record Point(double x, double y, double z) {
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
                    || filter == CaptureMode.BIOME && (category == CaptureMode.EDGE || category == CaptureMode.CAVE && label != null);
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
    private final List<Location> sites;
    private final DurationProfile durations;
    private final CameraRails rails;
    private CaptureRequest.Motion incoming;

    private Director(CaptureRequest request, Terrain terrain, Map<String, String> labels, List<Location> sites,
                     DurationProfile durations, CameraRails.CurveFactory curves) {
        this.request = request;
        this.mode = request.intent().mode();
        this.terrain = terrain;
        this.labels = labels;
        this.sites = sites;
        this.durations = durations;
        this.rails = new CameraRails(terrain, request, curves);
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

    public static Take generate(CaptureRequest request, Terrain terrain, Map<String, String> labels,
                                List<Location> sites, DurationProfile durations, CameraRails.CurveFactory curves) {
        return new Director(request, terrain, labels, sites,
                durations == null ? DurationProfile.DEFAULT : durations, curves).compose();
    }

    private Take compose() {
        switch (mode) {
            case ENTITY, RIDE, GROUP, DUEL -> filmSubject(request.subject());
            case DREAM -> returnToPlayer(Math.min(3.5, durations.respawnSeconds()));
            case RESPAWN -> returnToPlayer(durations.respawnSeconds());
            case SLEEP -> returnToPlayer(1.4);
            default -> {
                scout();
                switch (mode) {
                    case DIMENSION_INTRO -> {
                        introduction(durations.introSeconds());
                        returnToPlayer(2.75);
                    }
                    case WORLD_INTRO -> {
                        worldIntro(durations.introSeconds());
                        returnToPlayer(3.75);
                    }
                    case TRAVEL -> {
                        travel(durations.travelSeconds());
                        returnToPlayer(2.25);
                    }
                    case TOUR -> tour(durations.tourSeconds());
                    case MANUAL, AFK, DEATH -> montage();
                    case BUILDING, STRUCTURE -> exteriorPreview();
                    default -> preview();
                }
            }
        }
        if (shots.isEmpty()) throw new NoSubject(mode);
        double expected = switch (mode) {
            case MANUAL, ENTITY, RIDE, DUEL, GROUP -> durations.sceneSeconds();
            case AFK -> durations.afkSegmentSeconds();
            case DEATH -> durations.deathSeconds();
            case WORLD_INTRO, DIMENSION_INTRO -> durations.introSeconds();
            case TRAVEL -> durations.travelSeconds();
            case TOUR -> durations.tourSeconds();
            case SLEEP, RESPAWN, DREAM, BUILDING, STRUCTURE -> 0;
            default -> durations.sceneSeconds();
        };
        if (expected > 0) balanceDuration(expected);
        String id = "sc_" + Long.toUnsignedString(segmentSeed, 36);
        return new Take(request, id, shots);
    }

    private void balanceDuration(double expected) {
        double total = shots.stream().mapToDouble(Shot::duration).sum();
        if (Math.abs(total - expected) < 1.0e-6) return;
        double reserved = shots.size() > 1 && shots.get(shots.size() - 1).family().equals("return_home")
                ? shots.get(shots.size() - 1).duration() : 0;
        if (reserved == 0 && shots.size() == 1 && shots.get(0).family().equals("return_home")) return;
        double factor = (expected - reserved) / (total - reserved);
        for (int index = 0; index < shots.size(); index++) {
            Shot old = shots.get(index);
            if (old.family().equals("return_home")) continue;
            var frames = old.frames().stream().map(frame -> new CameraFrame(frame.time() * factor, frame.x(), frame.y(), frame.z(),
                    frame.yaw(), frame.pitch(), frame.roll(), frame.fov(), frame.targetX(), frame.targetY(), frame.targetZ())).toList();
            shots.set(index, new Shot(old.id(), old.duration() * factor, frames, old.caption(), old.family(), old.rig()));
        }
    }

    private void introduction(double target) {
        double budget = Math.max(4.0, target - 2.75);
        if (candidates.stream().anyMatch(option -> option.family.startsWith("distant"))) {
            if (!select(false, option -> !option.family.startsWith("distant") && option.category != CaptureMode.PORTRAIT, 3.25)) {
                film("arrival_home", 3.25, ignored -> new View(player, player.offset(bearing, 5, 0), 65, 0));
            }
            budget -= 3.25;
            var locations = new HashSet<String>();
            for (int index = 0; budget > 1.25 && index < 32; index++) {
                if (budget < 4.0) break;
                boolean structure = index % 2 == 1;
                double duration = Math.min(budget, Math.min(9.0, Math.max(4.5, budget / 3.0)));
                Predicate<Candidate> fresh = option -> option.family.startsWith("distant") && !shown.contains(option.place)
                        && !locations.contains(option.label);
                boolean selected = select(false, option -> fresh.test(option)
                                && (option.category == CaptureMode.STRUCTURE) == structure, duration)
                        || select(false, fresh, duration)
                        || select(false, option -> option.category != CaptureMode.PORTRAIT, duration);
                if (!selected) break;
                budget -= duration;
                String caption = shots.get(shots.size() - 1).caption();
                if (caption != null) locations.add(caption);
            }
            fillRemainder(budget);
            return;
        }
        for (int index = 0; budget > 1.25 && index < 32; index++) {
            if (budget < 4.0) break;
            double duration = Math.min(budget, Math.min(9.0, Math.max(4.5, budget / 3.0)));
            boolean selected = select(false, option -> option.category != CaptureMode.PORTRAIT
                    && !shown.contains(option.place), duration)
                    || select(false, option -> option.category != CaptureMode.PORTRAIT, duration);
            if (!selected) break;
            budget -= duration;
        }
        fillRemainder(budget);
        if (shots.isEmpty()) select(false, option -> true, 4.5);
    }

    private void worldIntro(double target) {
        double budget = Math.max(4.0, target - 3.75);
        for (int index = 0; budget > 1.25 && index < 32; index++) {
            if (budget < 4.0) break;
            double duration = Math.min(budget, Math.min(10.0, Math.max(4.5, budget / 3.0)));
            boolean selected = select(false, option -> option.category != CaptureMode.PORTRAIT
                    && !shown.contains(option.place), duration)
                    || select(false, option -> option.category != CaptureMode.PORTRAIT, duration);
            if (!selected) break;
            budget -= duration;
        }
        fillRemainder(budget);
        if (shots.isEmpty()) select(false, option -> true, 5.75);
    }

    private void travel(double target) {
        double budget = Math.max(3.0, target - 2.25);
        for (int index = 0; budget > 1.25 && index < 8; index++) {
            if (budget < 3.0) break;
            double duration = Math.min(budget, Math.min(14.0, Math.max(4.0, budget / 2.0)));
            boolean selected = select(false, option -> !shown.contains(option.place), duration)
                    || select(false, option -> true, duration);
            if (!selected) break;
            budget -= duration;
        }
        fillRemainder(budget);
        if (shots.isEmpty()) select(false, option -> true, 4.0);
    }

    private void tour(double target) {
        double budget = Math.max(5.0, target);
        for (int index = 0; budget > 1.25 && index < 32; index++) {
            if (budget < 3.5) break;
            double duration = Math.min(budget, Math.min(9.0, Math.max(4.0, budget / 5.0)));
            boolean selected = select(false, option -> option.category != CaptureMode.PORTRAIT
                    && !shown.contains(option.place), duration)
                    || select(false, option -> option.category != CaptureMode.PORTRAIT, duration);
            if (!selected) break;
            budget -= duration;
        }
        fillRemainder(budget);
        if (shots.isEmpty()) select(false, option -> true, 5.5);
    }

    private void exteriorPreview() {
        var best = candidates.stream().filter(option -> option.matches(mode)).max(Comparator.comparingDouble(this::rank))
                .orElseThrow(() -> new NoSubject(mode));
        for (String size : List.of("Wide", "Medium", "Near")) {
            select(false, option -> option.matches(mode) && option.place.equals(best.place) && option.family.endsWith(size), 4.5);
        }
        if (shots.isEmpty()) throw new NoSubject(mode);
    }

    private void preview() {
        double budget = Math.max(5.0, durations.sceneSeconds());
        for (int index = 0; budget > 1.25 && index < 16; index++) {
            if (budget < 3.5) break;
            double duration = Math.min(budget, Math.min(8.0, Math.max(4.0, budget / 3.0)));
            boolean selected = select(mode == CaptureMode.PORTRAIT, option -> !shown.contains(option.place)
                    && (mode == CaptureMode.STILL || option.matches(mode)), duration);
            if (!selected && mode != CaptureMode.CAVE && mode != CaptureMode.LIGHT) {
                selected = select(mode == CaptureMode.PORTRAIT, option -> (mode == CaptureMode.STILL || option.matches(mode))
                        && !recent.contains(option.family + "_" + option.place), duration);
            }
            if (!selected) break;
            budget -= duration;
        }
        if (shots.isEmpty()) throw new NoSubject(mode);
    }

    private void montage() {
        boolean idle = mode == CaptureMode.AFK;
        double target = idle ? durations.afkSegmentSeconds()
                : mode == CaptureMode.DEATH ? durations.deathSeconds() : durations.sceneSeconds();
        var rhythm = random("rhythm");
        int count = Math.max(1, (int) Math.round(target / (idle ? 7.5 : 4.5)));
        double portraitChance = switch (request.preference()) {
            case PORTRAIT -> 0.8;
            case BALANCED -> 0.44;
            case SCENERY -> 0.12;
        };
        double budget = target;
        for (int index = 0; index < count; index++) {
            boolean portrait = rhythm.nextDouble() < portraitChance
                    || !idle && index == count - 1 && request.preference() != CaptureRequest.Preference.SCENERY
                    && shots.stream().noneMatch(shot -> shot.family().startsWith("portrait"));
            int left = count - index;
            double seconds = left == 1 ? budget : Math.min(budget - 3 * (left - 1),
                    Math.max(3, Math.round(budget / left * rhythm.nextDouble(0.8, 1.2) * 4) / 4.0));
            if (!select(portrait, option -> !shown.contains(option.place), seconds)
                    && !select(portrait, option -> true, seconds)) break;
            budget -= seconds;
        }
    }

    private void fillRemainder(double budget) {
        if (budget < 2.5) return;
        if (!select(false, option -> option.category != CaptureMode.PORTRAIT, budget)) {
            select(false, option -> true, budget);
        }
    }

    private boolean select(boolean portrait, Predicate<Candidate> accepts, double duration) {
        for (int attempt = 0; attempt < 6; attempt++) {
            Candidate chosen = choose(portrait, accepts, duration);
            if (chosen == null) return false;
            if (record(chosen, duration)) {
                shown.add(chosen.place);
                return true;
            }
            candidates.remove(chosen);
        }
        return false;
    }

    private Candidate choose(boolean portrait, Predicate<Candidate> accepts, double duration) {
        var families = new LinkedHashMap<CaptureMode, Candidate>();
        for (Candidate option : candidates) {
            if (!accepts.test(option)) continue;
            Candidate current = families.get(option.category);
            if (current == null || rank(option) > rank(current)) families.put(option.category, option);
        }
        return families.values().stream().max(Comparator.comparingDouble(option -> {
            double bonus = (option.category == CaptureMode.PORTRAIT) == portrait ? 2.1 : 0;
            if (incoming != null) {
                var first = sample(option.path, 0, duration, request.yaw());
                var second = sample(option.path, 0.2 / duration, duration, first.yaw());
                bonus -= incoming.mismatch(CaptureRequest.Motion.between(first, second));
            }
            String theme = option.water() ? "water" : option.category.name();
            return rank(option) + bonus + random("theme" + shots.size() + theme).nextDouble(1.45);
        })).orElse(null);
    }

    private boolean record(Candidate chosen, double duration) {
        boolean hold = switch (mode) {
            case STILL -> true;
            case BUILDING, STRUCTURE -> chosen.family.endsWith("Medium");
            case DIMENSION_INTRO -> !shots.isEmpty() && shots.size() % 3 == 2;
            case TOUR -> shots.size() == 1;
            case AFK, MANUAL -> random("hold" + shots.size()).nextDouble() < (still ? 0.65 : mode == CaptureMode.AFK ? 0.33 : 0.15);
            default -> false;
        };
        String name = chosen.family + "_" + chosen.place;
        if (hold) {
            View fixed = chosen.path.apply(0.5);
            return film(name + "_still", duration, ignored -> fixed, chosen.label);
        }
        return film(name, duration, chosen.path, chosen.label);
    }

    private double rank(Candidate option) {
        double score = option.score + random("take" + shots.size() + option.family + option.place).nextDouble(0.55);
        if (shots.isEmpty() && (mode == CaptureMode.WORLD_INTRO || mode == CaptureMode.DIMENSION_INTRO || mode == CaptureMode.TOUR)) {
            if (option.family.endsWith("Wide") || option.family.endsWith("Descend")) score += 1.35;
            if (option.family.endsWith("Near")) score -= 1.1;
        }
        for (int index = Math.max(0, recent.size() - 6); index < recent.size(); index++) {
            String past = recent.get(index);
            double weight = 1.0 / (recent.size() - index);
            if (past.startsWith(option.family + "_")) score -= 3.4 * weight;
            if (past.contains("_" + option.place)) score -= 4 * weight;
            if (option.water() && (past.startsWith("river") || past.startsWith("lake") || past.startsWith("shore"))) score -= 1.5 * weight;
        }
        return score;
    }

    private Terrain.Column column(Point point) {
        return terrain.at((int) Math.floor(point.x), (int) Math.floor(point.z));
    }

    private void scout() {
        if (mode == CaptureMode.CAVE) {
            tunnels();
            return;
        }
        lights();
        if (mode == CaptureMode.LIGHT) return;
        Terrain.Column home = column(player);
        boolean enclosed = terrain.enclosed() || home != null && !home.sky() && (home.ceiling() < request.y() + 14 || home.surface() > request.y() + 16);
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
        var cameras = new LandmarkCameras(terrain, player, labels, request, direction, segmentSeed);
        cameras.collect(candidates, enclosed);
        for (Location site : sites) {
            if (site.route().isEmpty()) cameras.distant(candidates, site);
            else distantPassage(site);
        }
        if (enclosed || home != null && !home.sky()) tunnels();
        if (request.subject() != null && request.subject().identity() != null && (mode == CaptureMode.AFK || mode == CaptureMode.MANUAL)) {
            var subject = request.subject();
            Point center = new Point(subject.centerX(), subject.centerY(), subject.centerZ());
            double distance = Math.max(2.6, Math.max(subject.width(), subject.height()) * 1.8);
            double angle = subjectAngle(center, center.angle(player), distance);
            String place = "e" + Integer.toUnsignedString(subject.identity().hashCode(), 36);
            add("life", place, false, 1.1, progress -> new View(center.offset(angle, distance, 0.45)
                    .offset(angle + RIGHT * direction, (progress - 0.5) * (still ? 0.3 : 1.6), 0), center, 46, 0));
        }
        if (candidates.isEmpty()) {
            if (terrain.enclosed() && !terrain.clear(player.x, player.y, player.z)) throw new NoSubject(mode);
            add("hold", "home", false, 0, progress -> new View(player, player.offset(bearing, 5, 0), 65, 0));
        }
    }

    private boolean visibleLight(Point eye, Point focus) {
        double distance = eye.distance(focus);
        if (distance < 1.7 || distance > 20) return false;
        for (double span = 0; span < distance; span += 0.25) {
            Point point = eye.mix(focus, span / distance);
            if (Math.floor(point.x) == Math.floor(focus.x) && Math.floor(point.y) == Math.floor(focus.y)
                    && Math.floor(point.z) == Math.floor(focus.z)) return true;
            if (terrain.occupied(point.x, point.y, point.z)) return false;
        }
        return true;
    }

    private void lights() {
        int added = 0;
        for (var source : terrain.lights()) {
            Point focus = new Point(source.x(), source.y(), source.z());
            if (!terrain.reachableLight(player.x, player.y, player.z, source)) continue;
            String place = "l" + (int) Math.floor(source.x()) + "z" + (int) Math.floor(source.z()) + "y" + (int) Math.floor(source.y());
            double facing = focus.angle(player);
            for (double turn : new double[]{0, 0.65, -0.65, 1.4, -1.4, Math.PI}) {
                double angle = facing + turn;
                Point start = focus.offset(angle, 4.5, 0.85);
                Point end = focus.offset(angle + direction * (still ? 0.06 : 0.4), still ? 4.3 : 3.15, 0.45);
                if (!visibleLight(start, focus) || !visibleLight(start.mix(end, 0.5), focus) || !visibleLight(end, focus)) continue;
                if (terrain.enclosed() && (!terrain.clear(start.x, start.y, start.z) || !terrain.clear(end.x, end.y, end.z))) continue;
                double score = 0.48 + source.emission() * 0.05 - (source.size() - 1) * 0.24 - player.distance(focus) * 0.012;
                candidates.add(new Candidate("light", place, CaptureMode.LIGHT, null, score,
                        progress -> new View(start.mix(end, progress), focus, 43, 0)));
                added++;
                break;
            }
            if (added >= 5) break;
        }
    }

    private void tunnels() {
        int index = 0;
        for (var tunnel : terrain.tunnels(player.x, player.y, player.z)) {
            String place = "t" + index++;
            var path = passage(tunnel.points(), place, tunnel.opening());
            var middle = column(path.apply(0.5).eye());
            String label = middle == null || middle.biome() == null ? null : biomeLabel(middle.biome());
            candidates.add(new Candidate("cave", place, CaptureMode.CAVE, label, 1.25 + tunnel.score(), path));
            if (mode == CaptureMode.EDGE) {
                var start = column(path.apply(0).eye());
                var end = column(path.apply(1).eye());
                if (start != null && end != null && start.biome() != null && end.biome() != null && !start.biome().equals(end.biome())) {
                    candidates.add(new Candidate("cave", place, CaptureMode.EDGE,
                            biomeLabel(start.biome()) + " / " + biomeLabel(end.biome()), tunnel.score(), path));
                }
            }
        }
    }

    private String biomeLabel(String id) {
        return labels.getOrDefault("biome:" + id, id.substring(id.indexOf(':') + 1).replace('_', ' '));
    }

    private void distantPassage(Location site) {
        String place = "c" + Integer.toUnsignedString(site.key().hashCode(), 36);
        var path = passage(site.route(), place, false);
        if (!site.structure()) {
            candidates.add(new Candidate("distantCave", place, CaptureMode.BIOME, biomeLabel(site.id()), 0.6 + site.score(), path));
            return;
        }
        Point center = new Point(site.centerX(), site.centerY(), site.centerZ());
        var box = new Framing.Box(site.length(), site.width(), site.height(), site.angle());
        for (double fill : new double[]{0.94, 0.75, 0.5}) {
            String scale = fill > 0.9 ? "Near" : fill > 0.6 ? "Medium" : "Wide";
            candidates.add(new Candidate("distantCaveStructure" + scale, place, CaptureMode.STRUCTURE,
                    labels.getOrDefault(site.key(), site.id()), site.score(), progress -> {
                Point eye = path.apply(progress).eye();
                double distance = center.distance(eye);
                double elevation = Math.asin((eye.y - center.y) / distance);
                double coverage = Framing.coverage(box, center.angle(eye), elevation, 90, request.aspect(), request.letterbox(), distance);
                double lens = Math.toDegrees(2 * Math.atan(coverage / fill));
                return new View(eye, center, Math.max(20, Math.min(100, lens)), 0);
            }));
        }
    }

    private DoubleFunction<View> passage(List<Tunnels.Point> points, String place, boolean opening) {
        var rail = new GlideRail(points.stream().map(point -> new Point(point.x(), point.y(), point.z())).toList());
        double travel = Math.min(still ? 6 : 20, Math.max(0, rail.length() - 2.5));
        double start = opening ? Math.max(0, rail.length() - travel - 0.6)
                : random("cave" + place).nextDouble() * Math.max(0, rail.length() - travel - 3);
        Point middle = rail.at(start + travel * 0.5);
        Point forward = rail.at(start + travel * 0.5 + 4);
        Point light = terrain.lights().stream().map(source -> new Point(source.x(), source.y(), source.z()))
                .filter(point -> forward.distance(point) < 3.5 && visibleLight(middle, point)
                        && Math.abs(Math.IEEEremainder(middle.angle(point) - middle.angle(forward), 2 * Math.PI)) < 0.65)
                .min(Comparator.comparingDouble(forward::distance)).orElse(null);
        return progress -> {
            double position = start + progress * travel;
            Point eye = rail.at(position);
            Point near = rail.at(position + 1.4);
            Point far = rail.at(position + 5);
            Point focus = near.mix(far, 0.62);
            if (light != null) {
                double emphasis = Math.max(0, 1 - Math.abs(progress - 0.5) * 4);
                focus = focus.mix(light, 0.62 * ease(emphasis));
            }
            if (eye.distance(focus) < 1.5) {
                Point back = rail.at(position - 1.8);
                focus = back.mix(eye, 2.2);
            }
            if (Math.hypot(focus.x - eye.x, focus.z - eye.z) < 0.08) focus = focus.offset(bearing, 0.1, 0);
            return new View(eye, focus, still ? 63 : 67 - 4 * ease(progress), 0);
        };
    }

    private boolean openLine(double angle, double radius) {
        for (double distance = 0.75; distance <= radius; distance += 0.5) {
            var sample = column(player.offset(angle, distance, 0));
            if (sample == null || sample.floor() > player.y || sample.ceiling() <= player.y) return false;
        }
        return true;
    }

    private void add(String family, String place, boolean portrait, double score, DoubleFunction<View> path) {
        if (terrain.enclosed()) {
            for (int step = 0; step <= 16; step++) {
                Point eye = path.apply(step / 16.0).eye();
                if (!terrain.clear(eye.x, eye.y, eye.z)) return;
            }
        }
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
                double fov = lens - 3 * ease(progress);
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
        double distance = Math.min(rail.length() * 0.78, still ? 6 : 27);
        double start = (rail.length() - distance) * random("offset" + place).nextDouble(0.12, 0.88);
        double fixed = rail.heading(start + distance / 2) + RIGHT * direction;
        double drift = route.kind() != Waterways.Kind.RIVER || still ? 0 : random("bank" + place).nextDouble(-0.24, 0.24);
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
                double bearing = rail.heading(position);
                double cross = Math.min(3.4, rail.width(position) * Math.abs(drift)) * Math.signum(drift) * Math.cos(Math.PI * progress);
                Point eye = rail.at(position).offset(bearing + RIGHT, cross, (side ? 2.3 : 1.52) + lift);
                double heading = side ? fixed : bearing;
                double bend = Math.IEEEremainder(rail.heading(position + 2) - rail.heading(position - 2), 2 * Math.PI);
                double bank = side || still ? 0 : Math.max(-2.4, Math.min(2.4, -bend * 4)) * Math.sin(Math.PI * progress);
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
        double base = switch (mode) {
            case RIDE -> 14.5;
            case DUEL -> 11.25;
            case ENTITY -> 9.5;
            default -> 5.0;
        };
        if (mode == CaptureMode.DUEL && center.distance(player) <= 2) base = 5.0;
        double scale = Math.max(0.5, durations.sceneSeconds() / base);
        if (mode == CaptureMode.DUEL && center.distance(player) > 2) {
            double axis = player.angle(center);
            double shoulder = axis + direction * RIGHT;
            angle = preferred - direction * 0.64;
            Point from = player.offset(axis, -1.4, 0.32).offset(shoulder, 0.61, 0);
            Point reverse = center.offset(axis, 0.72 + span * 0.55, 0.3).offset(shoulder, 0.42 + span * 0.43, 0);
            film("shoulder_master", Math.max(2.0, 3.5 * scale), progress -> new View(from.offset(axis, still ? 0 : 0.45 * progress, 0),
                    center, 63 - (still ? 1 : 5) * ease((progress - 0.37) / 0.63), 0));
            film("reverse_player", Math.max(2.0, 2.75 * scale), progress -> new View(reverse, player, 52, 0));
        }
        double viewAngle = angle;
        film("subject_" + mode.name().toLowerCase(Locale.ROOT), Math.max(2.5, (mode == CaptureMode.RIDE ? 10 : 5) * scale), progress -> {
            double orbit = direction * (progress - 0.5) * (still ? 0.1 : mode == CaptureMode.RIDE ? 0.34 : 0.72);
            double lift = Math.min(4, distance * 0.18) * (mode == CaptureMode.DUEL ? 0.25 : 1);
            return new View(center.offset(viewAngle + orbit, distance, lift), center.lift(mode == CaptureMode.RIDE ? 0 : subject.height() * 0.07), 50,
                    still || mode != CaptureMode.DUEL ? 0 : direction * 2.5 * (1 - ease(progress / 0.8)));
        });
        if (mode == CaptureMode.ENTITY || mode == CaptureMode.RIDE) {
            film("subject_detail", Math.max(2.0, 4.5 * scale), progress -> {
                double rise = subject.height() * (mode == CaptureMode.RIDE ? 0.08 : 0.14 + 0.07 * ease(progress));
                Point eye = center.offset(viewAngle, distance * (0.91 - (still ? 0.02 : 0.16) * progress), rise)
                        .offset(side, (progress - 0.5) * span * (still ? 0.08 : 0.45), 0);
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
        Point desired = bed == null ? end.offset(bearing, still ? -1.4 : -4.2, still ? 0.35 : 1.7)
                : new Point(bed.centerX(), bed.centerY() + 1.35, bed.centerZ()).offset(bearing, -1.1, 0);
        Point start = terrain.enclosed() && bed == null ? clearReturn(end, desired) : desired;
        double pitch = Math.toRadians(request.pitch());
        film("return_home", duration, progress -> {
            double settle = 1 - Math.pow(1 - progress, 2);
            Point eye = start.mix(end, settle);
            Point look = end.offset(bearing, Math.cos(pitch) * 8, -Math.sin(pitch) * 8);
            return new View(eye, player.mix(look, ease((progress + 0.14) / 0.94)), 59 + 11 * progress, 0);
        });
    }

    private Point clearReturn(Point end, Point desired) {
        Point clear = end;
        for (int step = 1; step <= 24; step++) {
            Point probe = end.mix(desired, step / 24.0);
            if (!terrain.clear(probe.x, probe.y, probe.z)) break;
            clear = probe;
        }
        return clear;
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

    private boolean film(String name, double duration, DoubleFunction<View> path, String caption) {
        Shot shot = rails.plan("shot_" + shots.size(), name, duration, caption, path);
        if (shot == null) return false;
        List<CameraFrame> frames = shot.frames();
        incoming = CaptureRequest.Motion.between(frames.get(frames.size() - 2), frames.get(frames.size() - 1));
        shots.add(shot);
        recent.add(name);
        return true;
    }
}
