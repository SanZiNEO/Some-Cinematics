package com.immersivecinematics.some_cinematics.generation;

import com.immersivecinematics.some_cinematics.generation.CaptureRequest.Member;
import java.util.List;

public final class Visibility {
    @FunctionalInterface
    public interface SightLine {
        boolean blocked(double targetX, double targetY, double targetZ);
    }

    private Visibility() {}

    public static List<Member> cast(CaptureRequest request, Shot.Source focus, String name) {
        if (focus == Shot.Source.PLAYER) {
            return List.of(new Member(request.x(), request.y(), request.z(), 0.6, request.eyeHeight() / 0.9));
        }
        var subject = request.subject();
        if (subject == null) return List.of();
        if (name.startsWith("subject_group")) return subject.members();
        if (focus != Shot.Source.ENTITY) return List.of();
        return List.of(new Member(subject.centerX(), subject.centerY() - subject.height() / 2, subject.centerZ(),
                Math.min(subject.width(), subject.depth()), subject.height()));
    }

    public static double importance(double fraction, boolean close) {
        double edge = Math.min(1, Math.max(0, Math.min(fraction, 1 - fraction) / 0.28));
        double floor = close ? 0.7 : 0.12;
        return floor + (1 - floor) * edge * edge * (3 - 2 * edge);
    }

    public static double occlusion(double eyeX, double eyeZ, Member member, boolean close, SightLine line) {
        double horizontal = member.x() - eyeX, depth = member.z() - eyeZ;
        double scale = member.width() * 0.36 / Math.max(0.01, Math.hypot(horizontal, depth));
        double shoulder = member.foot() + member.height() * 0.66;
        double score = line.blocked(member.x(), member.foot() + member.height() * 0.88, member.z()) ? (close ? 0.48 : 0.32) : 0;
        if (line.blocked(member.x() + depth * scale, shoulder, member.z() - horizontal * scale)) score += 0.14;
        if (line.blocked(member.x() - depth * scale, shoulder, member.z() + horizontal * scale)) score += 0.14;
        if (line.blocked(member.x(), member.foot() + member.height() * 0.50, member.z())) score += 0.19;
        if (line.blocked(member.x(), member.foot() + member.height() * 0.21, member.z())) score += close ? 0.05 : 0.21;
        return score;
    }
}
