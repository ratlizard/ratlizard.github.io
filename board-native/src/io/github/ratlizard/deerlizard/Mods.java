package io.github.ratlizard.deerlizard;

import android.content.Context;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The game's modes: the plain game, and each mod in the APK's mods/ folder
 * (build.sh's MODS). A mod's folder holds its name, in label, and the forks
 * it replaces: program.data and program.rsrc for the program, scenario.data
 * and scenario.rsrc for Cythera Data. A fork the folder lacks is the plain
 * game's. The pause screen has a button for each mode (BoardMenu), the mode
 * chosen is kept for the next launch, and every mode shares the one set of
 * saves (the maintainer, 19 December 2026).
 */
final class Mods {
    static final String TAG = MainActivity.TAG;
    static final String PLAIN = "plain";

    /** The modes' ids and names, the plain game first. */
    static String[][] list(Context context) {
        List<String[]> out = new ArrayList<>();
        out.add(new String[] { PLAIN, "Plain" });
        try {
            String[] ids = context.getAssets().list("mods");
            if (ids != null) {
                Arrays.sort(ids);
                for (String id : ids) {
                    String label = new String(Emulator.readAll(context.getAssets().open("mods/" + id + "/label")), StandardCharsets.UTF_8).trim();
                    out.add(new String[] { id, label });
                }
            }
        } catch (IOException e) {
            Log.w(TAG, "[mods] " + e);
        }
        return out.toArray(new String[0][]);
    }

    static String label(Context context, String id) {
        for (String[] m : list(context)) if (m[0].equals(id)) return m[1];
        return id;
    }

    static byte[] asset(Context context, String path) {
        try {
            return Emulator.readAll(context.getAssets().open(path));
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * The web pack ARCHIVE with the forks of mod ID in place of the plain
     * game's, as swap_program.py writes a pack: "KPK2", a 32-bit count, then
     * per file a 16-bit name length, the name, type, creator, 16-bit Finder
     * flags, and the data and resource forks, each a 32-bit length and its
     * bytes, all big-endian. The program is the one APPL file with creator
     * Delv, the scenario the one file named Cythera Data.
     */
    static byte[] apply(Context context, String id, byte[] archive) throws IOException {
        if (PLAIN.equals(id)) return archive;
        String at = "mods/" + id + "/";
        byte[][] program = { asset(context, at + "program.data"), asset(context, at + "program.rsrc") };
        byte[][] scenario = { asset(context, at + "scenario.data"), asset(context, at + "scenario.rsrc") };
        ByteBuffer in = ByteBuffer.wrap(archive);
        byte[] magic = new byte[4];
        in.get(magic);
        if (!"KPK2".equals(new String(magic, StandardCharsets.US_ASCII))) throw new IOException("the game is not a web pack, so mod " + id + " cannot be applied");
        int count = in.getInt();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(archive.length + (8 << 20));
        DataOutputStream out = new DataOutputStream(bytes);
        out.write(magic);
        out.writeInt(count);
        int programs = 0, scenarios = 0;
        for (int i = 0; i < count; i++) {
            int start = in.position();
            int nameLen = in.getShort() & 0xFFFF;
            byte[] name = new byte[nameLen];
            in.get(name);
            byte[] kind = new byte[4], creator = new byte[4];
            in.get(kind);
            in.get(creator);
            in.getShort();   // Finder flags
            int head = in.position() - start;
            int dataAt = in.position() + 4, dataLen = in.getInt();
            in.position(dataAt + dataLen);
            int rsrcAt = in.position() + 4, rsrcLen = in.getInt();
            in.position(rsrcAt + rsrcLen);
            String path = new String(name, StandardCharsets.UTF_8);
            byte[][] with = null;
            if (Arrays.equals(kind, "APPL".getBytes(StandardCharsets.US_ASCII)) && Arrays.equals(creator, "Delv".getBytes(StandardCharsets.US_ASCII))) {
                with = program;
                programs++;
            } else if (path.substring(path.lastIndexOf('/') + 1).equals("Cythera Data")) {
                with = scenario;
                scenarios++;
            }
            if (with == null || (with[0] == null && with[1] == null)) {
                out.write(archive, start, in.position() - start);
                continue;
            }
            out.write(archive, start, head);
            if (with[0] != null) { out.writeInt(with[0].length); out.write(with[0]); }
            else out.write(archive, dataAt - 4, dataLen + 4);
            if (with[1] != null) { out.writeInt(with[1].length); out.write(with[1]); }
            else out.write(archive, rsrcAt - 4, rsrcLen + 4);
            Log.i(TAG, "[mods] " + id + ": " + path + " replaced");
        }
        if (programs != 1 || scenarios != 1) throw new IOException("the pack has " + programs + " programs and " + scenarios + " files named Cythera Data, not one of each");
        out.flush();
        return bytes.toByteArray();
    }
}
