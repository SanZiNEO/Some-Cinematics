package com.immersivecinematics.some_cinematics.integration.ic;

public final class IcLocalPlayback {

    private static String claimedScriptId;
    private static String claimedInstanceId;
    private static boolean followsCamera;

    private IcLocalPlayback() {}

    public static synchronized void claim(String scriptId, String instanceId, boolean remote) {
        if (!isExactPair(scriptId, instanceId)) {
            return;
        }
        claimedScriptId = scriptId;
        claimedInstanceId = instanceId;
        followsCamera = remote;
    }

    public static synchronized void release(String scriptId, String instanceId) {
        if (!isExactPair(scriptId, instanceId)) {
            return;
        }
        if (!scriptId.equals(claimedScriptId) || !instanceId.equals(claimedInstanceId)) {
            return;
        }
        claimedScriptId = null;
        claimedInstanceId = null;
        followsCamera = false;
    }

    public static synchronized boolean followsCamera() { return followsCamera; }

    public static synchronized boolean owns(String scriptId, String instanceId) {
        return isExactPair(scriptId, instanceId)
                && scriptId.equals(claimedScriptId)
                && instanceId.equals(claimedInstanceId);
    }

    private static boolean isExactPair(String scriptId, String instanceId) {
        return scriptId != null && !scriptId.isEmpty()
                && instanceId != null && !instanceId.isEmpty();
    }
}
