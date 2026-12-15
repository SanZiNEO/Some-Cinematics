package com.immersivecinematics.some_cinematics.generation;

import com.immersivecinematics.some_cinematics.analysis.Terrain;
import com.immersivecinematics.some_cinematics.api.CaptureMode;
import com.immersivecinematics.some_cinematics.generation.CameraMemory.Image;
import com.immersivecinematics.some_cinematics.generation.CameraMemory.Recall;
import com.immersivecinematics.some_cinematics.generation.Director.Candidate;
import com.immersivecinematics.some_cinematics.generation.Director.View;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.DoubleFunction;

final class PointPool {
    enum Type {
        LIGHT(1, 3), DETAIL(2, 5), CHARACTER(3, 7), STILL(2, 4), VIEW(3, 7),
        EXTERIOR(4, 10), REVEAL(5, 12), WATER(4, 12), PASSAGE(4, 12), DISTANT(6, 11), HORIZON(4, 8),
        DEPTH(5, 12), DRIFT(3, 7);

        final int min, max;

        Type(int min, int max) { this.min = min; this.max = max; }

        static Type of(Candidate option, CaptureMode mode) {
            String family = option.family();
            if (mode == CaptureMode.STILL || family.equals("tableau") || family.equals("hold")) return STILL;
            if (family.startsWith("distant")) return DISTANT;
            if (family.startsWith("horizon")) return HORIZON;
            if (family.equals("depthDrift")) return DRIFT;
            if (family.startsWith("depth")) return DEPTH;
            if (family.equals("life") || family.equals("portraitLock") || family.endsWith("Near")) return DETAIL;
            return switch (option.category()) {
                case LIGHT -> LIGHT;
                case PORTRAIT -> CHARACTER;
                case RIVER, SHORE, LAKE -> WATER;
                case CAVE -> PASSAGE;
                case STRUCTURE, BUILDING -> EXTERIOR;
                case MOUNTAIN, VALLEY -> REVEAL;
                default -> VIEW;
            };
        }

        int limit(Candidate option, Image image, double length, boolean dark, VisibilityProfile profile) {
            double detail = Math.min(1, image.field().size() / 17.0);
            double capacity = switch (this) {
                case LIGHT -> 0.52 * option.score() + (dark ? 0.25 : 0) + detail * 0.25;
                case WATER, PASSAGE -> length / 27 + 0.18 * detail;
                case DEPTH -> length / 24 + 0.65 * profile.change();
                case DRIFT -> 0.25 + 0.5 * detail + 0.25 * Math.min(1, profile.water() / 15);
                case CHARACTER, DETAIL -> length / 7 + 0.45 * detail;
                case EXTERIOR, REVEAL, DISTANT, HORIZON -> 0.3 * detail + image.distance() / 95 + length / 28;
                case STILL, VIEW -> 0.65 * detail + 0.3 * option.score() + length / 24;
            };
            return min + (int) Math.round((max - min) * Math.max(0, Math.min(1, capacity)));
        }
    }

    record Card(Candidate option, Image image, Type type, int limit, double quality, Recall recall,
                CaptureRequest.Motion start, CaptureRequest.Motion end, double length) {
        double span(int points) {
            return switch (type) {
                case WATER, PASSAGE -> Math.min(1, (4 + 2.7 * points) / Math.max(1, length));
                case DEPTH -> Math.min(1, 0.4 + 0.6 * points / limit);
                case LIGHT -> points == 1 ? 0.08 : points == 2 ? 0.54 : 1;
                default -> 0.52 + 0.48 * points / limit;
            };
        }

        DoubleFunction<View> path(int points, boolean hold) {
            if (hold) {
                View fixed = option.path().apply(0.5);
                return ignored -> fixed;
            }
            double span = span(points);
            if (span == 1) return option.path();
            double offset = switch (type) {
                case PASSAGE, REVEAL -> 1 - span;
                case DEPTH -> option.family().equals("depthApproach") ? 1 - span : 0;
                default -> (1 - span) / 2;
            };
            return progress -> option.path().apply(offset + progress * span);
        }
    }

    record Offer(Card card, VisibilityProfile visibility) {}

    final List<Card> cards;
    final Map<Integer, List<Offer>> tiers = new LinkedHashMap<>();

    PointPool(List<Candidate> candidates, CaptureRequest request, Terrain terrain, CameraMemory memory,
              int phase, SplittableRandom random) {
        CaptureMode mode = request.intent().mode();
        boolean dark = terrain.enclosed() || phase % 4 == 0;
        Map<Type, Map<String, List<Card>>> groups = new EnumMap<>(Type.class);
        for (Candidate option : candidates) {
            if (!eligible(mode, option)) continue;
            Image image = CameraMemory.inspect(option, terrain, request.aspect());
            if (mode == CaptureMode.AFK && memory.blocked(image, request.segment())) continue;
            Recall recall = memory.recall(image, phase);
            Type type = Type.of(option, mode);
            double length = 0;
            var previous = option.path().apply(0).eye();
            for (int step = 1; step <= 8; step++) {
                var position = option.path().apply(step / 8.0).eye();
                length += previous.distance(position);
                previous = position;
            }
            VisibilityProfile profile = VisibilityProfile.applicable(option) && type != Type.STILL
                    ? VisibilityProfile.measure(terrain, option.box(), option.path(), phase) : VisibilityProfile.NEUTRAL;
            int limit = type.limit(option, image, length, dark, profile);
            double quality = Math.min(1.6, option.score()) + recall.novelty() * 1.9 - recall.penalty() + profile.score() * 0.35;
            if (type == Type.LIGHT) quality += dark ? 0.9 : -0.65;
            if (option.family().contains("Near") && image.distance() > 40) quality -= 1.1;
            if (option.family().equals("parallax") || option.family().equals("reveal")) quality -= 0.28;
            if (option.family().equals("life")) quality += 0.42;
            if (request.previous().contains(option.family() + "_" + option.place())) quality -= 1.5;
            quality += random.nextDouble(-0.55, 0.55);
            double seconds = (limit + type.min) * 0.7;
            if (type != Type.DISTANT) quality += VisibilityProfile.foliageScore(terrain, option.path(), seconds, length);
            var card = new Card(option, image, type, limit, quality, recall,
                    motion(option, seconds, 0), motion(option, seconds, 0.96), length);
            groups.computeIfAbsent(type, ignored -> new HashMap<>()).computeIfAbsent(image.scene(), ignored -> new ArrayList<>()).add(card);
        }
        cards = new ArrayList<>();
        Comparator<Card> best = Comparator.comparingDouble(Card::quality).reversed().thenComparing(card -> card.image.candidate());
        for (var group : groups.values()) {
            group.values().forEach(options -> options.sort(best));
            group.values().stream().sorted((first, second) -> best.compare(first.get(0), second.get(0))).limit(7)
                    .forEach(options -> cards.addAll(options.subList(0, Math.min(2, options.size()))));
        }
        for (Card card : cards) {
            for (int points = card.type.min; points <= card.limit; points++) {
                var profile = VisibilityProfile.applicable(card.option) ? VisibilityProfile.measure(terrain, card.option.box(),
                        card.path(points, card.type == Type.STILL), phase) : VisibilityProfile.NEUTRAL;
                tiers.computeIfAbsent(points, ignored -> new ArrayList<>()).add(new Offer(card, profile));
            }
        }
    }

    private static CaptureRequest.Motion motion(Candidate option, double duration, double fraction) {
        CameraFrame from = Director.sample(option.path(), fraction, duration, 0);
        return CaptureRequest.Motion.between(from, Director.sample(option.path(), fraction + 0.04, duration, from.yaw()));
    }

    private static boolean eligible(CaptureMode mode, Candidate option) {
        return switch (mode) {
            case AFK, DEATH, MANUAL, TRAVEL, STILL -> true;
            case WATER -> option.water() || option.family().startsWith("depth");
            case DIMENSION_INTRO, WORLD_INTRO, TOUR -> option.category() != CaptureMode.PORTRAIT;
            default -> option.matches(mode);
        };
    }
}
