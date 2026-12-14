package com.immersivecinematics.some_cinematics.integration.ic;

import com.google.gson.JsonObject;
import com.immersivecinematics.immersive_cinematics.math.path.PathEvaluator;
import com.immersivecinematics.immersive_cinematics.script.ScriptParser;
import com.immersivecinematics.immersive_cinematics.script.path.PathCollectionParser;
import com.immersivecinematics.some_cinematics.generation.Director.Point;
import net.minecraft.world.phys.Vec3;

import java.util.function.DoubleFunction;

public final class IcCurves {
    private IcCurves() {}

    public static DoubleFunction<Point> bind(JsonObject geometry, JsonObject timing, Point start, Point end) {
        try {
            var path = PathCollectionParser.parseGeometry(geometry, "geometry");
            var progress = PathCollectionParser.parseTiming(timing, "timing");
            var evaluator = new PathEvaluator();
            Vec3 from = new Vec3(start.x(), start.y(), start.z());
            Vec3 to = new Vec3(end.x(), end.y(), end.z());
            return time -> {
                Vec3 position = evaluator.position(path, from, to, progress.progress(time));
                return new Point(position.x, position.y, position.z);
            };
        } catch (ScriptParser.ScriptParseException problem) {
            throw new IllegalArgumentException("Invalid SC camera path", problem);
        }
    }
}
