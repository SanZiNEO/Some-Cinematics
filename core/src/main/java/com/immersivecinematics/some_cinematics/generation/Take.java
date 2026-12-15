package com.immersivecinematics.some_cinematics.generation;

import java.util.List;

public record Take(CaptureRequest request, String scriptId, List<Shot> shots) {
    public Take {
        shots = List.copyOf(shots);
    }

    public double duration() {
        return shots.stream().mapToDouble(Shot::duration).sum();
    }

    public String json() {
        return IcScriptWriter.write(scriptId, "Some Cinematics · " + request.segment(), shots, request);
    }

    public boolean needsCameraCenter() {
        for (Shot shot : shots) {
            if (shot.family().startsWith("distant")) return true;
            if (shot.family().startsWith("horizon")) continue;
            for (var frame : shot.frames()) {
                if (Math.hypot(frame.x() - request.x(), frame.z() - request.z()) > request.radius() + 1) return true;
            }
        }
        return false;
    }

    public CaptureRequest.Motion exitMotion() {
        var frames = shots.get(shots.size() - 1).frames();
        return CaptureRequest.Motion.between(frames.get(frames.size() - 2), frames.get(frames.size() - 1));
    }

    public String recentShots() {
        var recent = new java.util.ArrayList<>(List.of(request.previous().split(",")));
        shots.forEach(shot -> recent.add(shot.family()));
        recent.removeIf(String::isBlank);
        return String.join(",", recent.subList(Math.max(0, recent.size() - 12), recent.size()));
    }
}
