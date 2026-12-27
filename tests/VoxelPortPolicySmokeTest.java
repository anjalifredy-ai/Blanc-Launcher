import net.kdt.pojavlaunch.aerix.worldshare.VoxelPortPolicy;

public class VoxelPortPolicySmokeTest {
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] args) {
        for (String v : new String[]{"26.1", "26.1.1", "26.1.2", "26.2", "26.3"}) check(VoxelPortPolicy.supports(v), v);
        for (String v : new String[]{"1.21.11", "26.4", "26.3-rc-1", "", null}) check(!VoxelPortPolicy.supports(v), "unsupported " + v);

        String tail = "VoxelPort server relay started. Players connect via play.voxelport.in:26137";
        check("play.voxelport.in:26137".equals(VoxelPortPolicy.addressEvent("[12:00:01] [voxelport-host/INFO]: " + tail)), "plain");
        check(VoxelPortPolicy.addressEvent("[12:00:01] [voxelport-host/INFO]: (voxelport) " + tail) != null, "prefixed");
        check(VoxelPortPolicy.addressEvent("[12:00:01] [Render thread/INFO]: [System] [CHAT] " + tail) == null, "chat");
        check(VoxelPortPolicy.addressEvent("[12:00:01] [Render thread/INFO]: <Steve> " + tail) == null, "player text");

        check("rikky".equals(VoxelPortPolicy.subdomain(" Rikky.duckdns.org ")), "full name");
        check(VoxelPortPolicy.subdomain("a&b=1") == null, "injection");
        System.out.println("VoxelPortPolicy OK");
    }
}
