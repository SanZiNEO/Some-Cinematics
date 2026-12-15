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

    public Take atPlaybackPoint(boolean entityAvailable) {
        return new Take(request, scriptId, shots.stream().map(shot -> {
            var rig = shot.rig();
            var binding = new Shot.Rig(playbackSource(rig.origin(), entityAvailable), playbackSource(rig.focus(), entityAvailable),
                    rig.geometry(), rig.timing());
            return new Shot(shot.id(), shot.duration(), shot.frames(), shot.caption(), shot.family(), binding, shot.decision());
        }).toList());
    }

    private static Shot.Source playbackSource(Shot.Source source, boolean entityAvailable) {
        if (source == Shot.Source.WORLD || source == Shot.Source.ENTITY && !entityAvailable) return Shot.Source.ACTIVATION;
        return source;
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
