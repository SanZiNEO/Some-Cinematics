package com.immersivecinematics.some_cinematics.generation;

import com.immersivecinematics.some_cinematics.analysis.Terrain;
import com.immersivecinematics.some_cinematics.api.CaptureMode;
import com.immersivecinematics.some_cinematics.generation.Director.Candidate;
import com.immersivecinematics.some_cinematics.generation.PointPool.Card;
import com.immersivecinematics.some_cinematics.generation.PointPool.Type;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

final class Brain {
    private static final int WIDTH = 5;
    private record Cut(Card card, int points, String intent) {}
    private record Sequence(Sequence prior, Cut cut, int count, double score) {
        List<Cut> ordered() {
            var result = new ArrayList<Cut>(count);
            for (Sequence step = this; step.cut != null; step = step.prior) result.add(0, step.cut);
            return result;
        }
    }

    private final CaptureRequest request;
    private final CaptureMode mode;
    private final CameraMemory memory;
    private final Terrain terrain;
    private final CameraRails rails;
    private final SplittableRandom random;
    private final int phase;
    private final boolean idle;
    private final boolean intro;
    private final boolean reduced;

    Brain(CaptureRequest request, CameraMemory memory, Terrain terrain, CameraRails rails, SplittableRandom random, int phase) {
        this.request = request;
        this.memory = memory;
        this.terrain = terrain;
        this.rails = rails;
        this.random = random;
        this.phase = phase;
        mode = request.intent().mode();
        idle = mode == CaptureMode.AFK;
        intro = mode == CaptureMode.DIMENSION_INTRO || mode == CaptureMode.WORLD_INTRO;
        reduced = request.reducedMotion() || mode == CaptureMode.STILL;
    }

    List<Shot> compose(List<Candidate> candidates, double seconds) {
        var pool = new PointPool(candidates, request, terrain, memory, phase, random.split());
        if (pool.cards.isEmpty()) throw new Director.NoSubject(mode);
        int budget = budget(pool, seconds);
        Set<Card> rejected = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int attempt = 0; attempt < 8; attempt++) {
            List<Cut> plan = arrange(pool, budget, seconds, rejected);
            if (plan.isEmpty()) break;
            var shots = new ArrayList<Shot>();
            int spent = plan.stream().mapToInt(Cut::points).sum();
            double base = Math.min(1.55, seconds / plan.size() * 0.48);
            double unit = (seconds - base * plan.size()) / spent;
            double intensity = memory.intensity();
            for (Cut cut : plan) {
                Card card = cut.card;
                var option = card.option();
                double duration = base + unit * cut.points;
                boolean hold = mode == CaptureMode.STILL || card.type() == Type.STILL || idle && card.type() == Type.VIEW
                        && !VisibilityProfile.applicable(option)
                        && random.nextDouble() < (reduced ? 0.65 : 0.14);
                String family = option.family() + "_" + option.place() + (hold ? "_still" : "");
                Shot shot = rails.plan("shot_" + shots.size(), family, duration, option.label(), card.path(cut.points, hold));
                if (shot == null) {
                    rejected.add(card);
                    break;
                }
                shot = express(shot, cut, hold, intensity);
                intensity = shot.decision().technique().equals("neutral") ? Math.max(0, intensity - duration / 55) : 1;
                shots.add(shot);
            }
            if (shots.size() != plan.size()) continue;
            if (intro && !reduced) CameraLanguage.progression(shots);
            if (idle) memory.finish(shots, terrain, request.aspect(), phase, budget - spent);
            return shots;
        }
        for (Card card : pool.cards) {
            if (rejected.contains(card) || idle && card.type() == Type.DISTANT) continue;
            int points = Math.min(budget, card.limit());
            if (points < card.type().min) continue;
            boolean hold = mode == CaptureMode.STILL || card.type() == Type.STILL;
            var option = card.option();
            Shot shot = rails.plan("shot_0", option.family() + "_" + option.place() + (hold ? "_still" : ""),
                    seconds, option.label(), card.path(points, hold));
            if (shot == null) continue;
            List<Shot> fallback = List.of(express(shot, new Cut(card, points, purpose(card, 0, true)), hold, memory.intensity()));
            if (idle) memory.finish(fallback, terrain, request.aspect(), phase, budget - points);
            return fallback;
        }
        throw new Director.NoSubject(mode);
    }

    private Shot express(Shot shot, Cut cut, boolean hold, double intensity) {
        Card card = cut.card;
        String intent = cut.intent;
        if (VisibilityProfile.applicable(card.option())) {
            var profile = VisibilityProfile.measure(terrain, card.option().box(), shot::view, phase);
            if (profile.intent() != null) intent = profile.intent();
        }
        var decision = new Shot.Decision(card.image().scene(), card.image().candidate(), cut.points, intent,
                "neutral", card.recall().novelty());
        return CameraLanguage.express(shot, decision, mode, reduced || hold, intensity, phase);
    }

    private int budget(PointPool pool, double seconds) {
        double pace = switch (mode) {
            case AFK -> random.nextDouble(0.57, 0.8);
            case DEATH -> 1.08;
            case TOUR, WORLD_INTRO, DIMENSION_INTRO -> 0.82;
            case TRAVEL -> 0.95;
            default -> 0.9;
        };
        long fresh = pool.cards.stream().filter(card -> !card.recall().cooling() && card.recall().novelty() >= 0.35).count();
        if (idle && fresh < 4) pace *= 0.78;
        if (reduced) pace *= 0.84;
        int smallest = pool.cards.stream().mapToInt(card -> card.type().min).min().orElseThrow();
        return Math.max(smallest, (int) Math.round(seconds * pace) + (idle ? memory.credit() : 0));
    }

    private List<Cut> arrange(PointPool pool, int budget, double seconds, Set<Card> rejected) {
        var beams = new ArrayList<List<Sequence>>(budget + 1);
        for (int cost = 0; cost <= budget; cost++) beams.add(new ArrayList<>(WIDTH));
        beams.get(0).add(new Sequence(null, null, 0, 0));
        int maxCuts = Math.max(1, (int) (seconds / (idle ? 3.5 : 2.55)));
        boolean fresh = pool.cards.stream().anyMatch(card -> card.type().min <= budget && !rejected.contains(card)
                && (!idle || card.type() != Type.DISTANT) && !card.recall().cooling());
        boolean distant = pool.cards.stream().anyMatch(card -> card.option().family().startsWith("distant"));
        for (int spent = 0; spent < budget; spent++) {
            for (Sequence sequence : beams.get(spent)) {
                if (sequence.count >= maxCuts) continue;
                var values = new IdentityHashMap<Card, Double>();
                int last = sequence.cut == null ? memory.lastPoints() : sequence.cut.points;
                for (var tier : pool.tiers.entrySet()) {
                    int points = tier.getKey();
                    if (points > budget - spent) continue;
                    for (var offer : tier.getValue()) {
                        Card card = offer.card();
                        if (fresh && card.recall().cooling() || rejected.contains(card)) continue;
                        if (idle && card.type() == Type.DISTANT && spent + points > budget - 3) continue;
                        Double value = values.get(card);
                        if (value == null) {
                            value = evaluate(sequence, card, spent, budget, distant);
                            values.put(card, value);
                        }
                        if (!Double.isFinite(value)) continue;
                        double desired = card.limit() * (0.67 + 0.22 * card.recall().novelty());
                        double gain = value + expression(offer.visibility(), spent, spent + points == budget)
                                - 0.34 * Math.abs(points - desired) - (last == points ? 0.4 : 0);
                        double score = sequence.score + points * (gain + random.nextDouble(-0.35, 0.35));
                        List<Sequence> next = beams.get(spent + points);
                        if (next.size() == WIDTH && score <= next.get(WIDTH - 1).score) continue;
                        String intent = purpose(card, spent, spent + points == budget);
                        var candidate = new Sequence(sequence, new Cut(card, points, intent), sequence.count + 1, score);
                        int index = 0;
                        while (index < next.size() && next.get(index).score > score) index++;
                        next.add(index, candidate);
                        if (next.size() > WIDTH) next.remove(WIDTH);
                    }
                }
            }
        }
        for (int spent = budget; spent > 0; spent--) {
            List<Sequence> finishes = beams.get(spent);
            if (idle) finishes.removeIf(finish -> finish.cut.card.type() == Type.DISTANT);
            if (finishes.isEmpty()) continue;
            double best = Double.NEGATIVE_INFINITY;
            Sequence selected = null;
            for (Sequence finish : finishes) {
                double score = finish.score - Math.log(-Math.log(Math.max(1e-9, random.nextDouble()))) * 1.35;
                if (score > best) { best = score; selected = finish; }
            }
            return selected.ordered();
        }
        return List.of();
    }

    private double expression(VisibilityProfile profile, int spent, boolean end) {
        if (profile.intent() == null) return profile.score();
        double emphasis = switch (profile.intent()) {
            case "emerge_from_depth", "descend_into_water", "reveal" -> spent == 0 || intro ? 0.52 : 0.12;
            case "recede_into_depth", "surface", "conceal" -> end ? 0.52 : 0;
            case "silhouette" -> idle || reduced ? 0.48 : 0.12;
            case "glimpse" -> spent > 0 && !end ? 0.42 : 0;
            default -> 0;
        };
        return profile.score() + emphasis;
    }

    private double evaluate(Sequence sequence, Card card, int spent, int budget, boolean distant) {
        var image = card.image();
        var option = card.option();
        boolean portrait = option.category() == CaptureMode.PORTRAIT;
        double score = card.quality();
        boolean remote = option.family().startsWith("distant");
        if (idle && remote) {
            if (spent == 0 || memory.sinceDistant() < 50 || budget - spent < 9) return Double.NEGATIVE_INFINITY;
            score += Math.min(1.2, (memory.sinceDistant() - 70) / 60);
        }
        if (idle && option.family().startsWith("horizon") && request.segment() == 1) score -= 0.45;
        if (idle && option.family().startsWith("horizon") && memory.sinceDistant() < 18) score -= 0.85;
        double repetition = 0;
        int sameFamily = 0;
        for (Sequence step = sequence; step.cut != null; step = step.prior) {
            var other = step.cut.card.image();
            if (idle && (remote && (other.family().startsWith("distant") || other.family().equals("life"))
                    || other.family().startsWith("distant") && option.family().equals("life"))) return Double.NEGATIVE_INFINITY;
            if (image.scene().equals(other.scene()) || CameraMemory.sharedRoute(image, other)
                    || image.overlap(other) >= 0.72) return Double.NEGATIVE_INFINITY;
            if (image.family().equals(other.family())) sameFamily++;
            double cost = image.repetition(other);
            if (option.label() != null && option.label().equals(step.cut.card.option().label())) cost += 1.3;
            repetition = Math.max(repetition, cost * (step == sequence ? 1 : 0.55));
        }
        var prior = sequence.cut == null ? memory.last() : sequence.cut.card.image();
        var motion = sequence.cut == null ? request.entrance() : sequence.cut.card.end();
        if (motion != null) score -= motion.mismatch(card.start()) * 0.58;
        if (prior != null) {
            score -= memory.sequencePenalty(prior.family(), image.family());
            if (prior.distance() > image.distance() * 1.8) score += 0.4;
            if (prior.region().equals(image.region()) && prior.distance() > 14 && image.distance() < 6) score += 1.15;
            if (prior.family().equals(image.family())) score -= 1.6;
            if (prior.family().startsWith("horizon") && image.family().startsWith("horizon")) score -= 1.2;
        }
        if (portrait) {
            score += switch (request.preference()) {
                case PORTRAIT -> 2.6;
                case SCENERY -> -2.2;
                case BALANCED -> 0.65;
            };
            if (mode == CaptureMode.DEATH) score += 2.5;
            if (idle && request.segment() == 1 && spent == 0) score += 1.35;
        }
        if (intro || mode == CaptureMode.TOUR || mode == CaptureMode.TRAVEL) {
            if (remote && spent == 0) score -= 2.5;
            if (spent == 0) score += image.distance() > 12 ? 1.2 : -1;
            if (mode == CaptureMode.DIMENSION_INTRO && distant) {
                if (option.family().startsWith("distant")) score += spent == 0 ? -3 : 2.4;
                if (spent > 0 && (option.category() == CaptureMode.STRUCTURE) == (sequence.count % 2 == 0)) score += 0.5;
            }
            if (spent > budget * 0.72 && card.type() == Type.DETAIL) score += 0.85;
        }
        return score - repetition - sameFamily * 0.72;
    }

    private String purpose(Card card, int spent, boolean end) {
        if (mode == CaptureMode.DEATH && card.image().scene().equals("player")) return "loss";
        if (spent == 0 && (intro || mode == CaptureMode.TRAVEL || mode == CaptureMode.TOUR)) return "establish";
        if (end && card.image().scene().equals("player")) return "return";
        return switch (card.type()) {
            case LIGHT, DETAIL -> "detail";
            case PASSAGE, WATER -> "explore";
            case REVEAL, EXTERIOR -> "scale";
            case CHARACTER -> "character";
            default -> "observe";
        };
    }
}
