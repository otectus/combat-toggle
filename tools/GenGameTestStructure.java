import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPOutputStream;

/**
 * Generates the structure template the Forge GameTests run inside.
 *
 * <p>A GameTest needs a {@code StructureTemplate} NBT file, which is gzipped binary — not something
 * that can be hand-written into the repo as text. Rather than committing an opaque blob nobody can
 * regenerate, the blob is produced by this file and both are committed: the {@code .nbt} so the
 * normal build never depends on the tool, and the tool so the template stays reproducible and
 * reviewable.
 *
 * <p>The template is a 5x5x5 box with a solid floor at y=0 and air above, which is all the PvP,
 * attribution, and protection tests need.
 *
 * <p>Run with no dependencies (Java 11+ single-file source mode), from the repo root:
 * <pre>{@code java tools/GenGameTestStructure.java}</pre>
 */
public final class GenGameTestStructure {

    // NBT tag IDs.
    private static final byte TAG_END = 0;
    private static final byte TAG_INT = 3;
    private static final byte TAG_STRING = 8;
    private static final byte TAG_LIST = 9;
    private static final byte TAG_COMPOUND = 10;

    /** World data version for Minecraft 1.19.2. */
    private static final int DATA_VERSION = 3120;

    private static final int SIZE = 5;
    private static final String FLOOR_BLOCK = "minecraft:polished_andesite";

    private static final Path OUTPUT = Path.of(
            "src", "main", "resources", "data", "combattoggle", "structures", "ct_flat_5x5.nbt");

    public static void main(String[] args) throws IOException {
        Files.createDirectories(OUTPUT.getParent());
        try (OutputStream fos = new FileOutputStream(OUTPUT.toFile());
             DataOutputStream out = new DataOutputStream(new GZIPOutputStream(new BufferedOutputStream(fos)))) {
            writeTemplate(out);
        }
        System.out.println("Wrote " + OUTPUT.toAbsolutePath() + " (" + Files.size(OUTPUT) + " bytes)");
    }

    private static void writeTemplate(DataOutputStream out) throws IOException {
        // Root compound, unnamed.
        out.writeByte(TAG_COMPOUND);
        writeString(out, "");

        writeNamedInt(out, "DataVersion", DATA_VERSION);

        // size: [5, 5, 5]
        out.writeByte(TAG_LIST);
        writeString(out, "size");
        out.writeByte(TAG_INT);
        out.writeInt(3);
        out.writeInt(SIZE);
        out.writeInt(SIZE);
        out.writeInt(SIZE);

        // palette: [ {Name: air}, {Name: floor} ]
        out.writeByte(TAG_LIST);
        writeString(out, "palette");
        out.writeByte(TAG_COMPOUND);
        out.writeInt(2);
        writePaletteEntry(out, "minecraft:air");
        writePaletteEntry(out, FLOOR_BLOCK);

        // blocks: every position stated explicitly, so the test area is fully defined.
        out.writeByte(TAG_LIST);
        writeString(out, "blocks");
        out.writeByte(TAG_COMPOUND);
        out.writeInt(SIZE * SIZE * SIZE);
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                for (int z = 0; z < SIZE; z++) {
                    writeBlock(out, x, y, z, y == 0 ? 1 : 0);
                }
            }
        }

        // entities: empty list
        out.writeByte(TAG_LIST);
        writeString(out, "entities");
        out.writeByte(TAG_END);
        out.writeInt(0);

        out.writeByte(TAG_END); // end of root compound
    }

    private static void writePaletteEntry(DataOutputStream out, String blockId) throws IOException {
        out.writeByte(TAG_STRING);
        writeString(out, "Name");
        writeString(out, blockId);
        out.writeByte(TAG_END);
    }

    private static void writeBlock(DataOutputStream out, int x, int y, int z, int state) throws IOException {
        out.writeByte(TAG_LIST);
        writeString(out, "pos");
        out.writeByte(TAG_INT);
        out.writeInt(3);
        out.writeInt(x);
        out.writeInt(y);
        out.writeInt(z);

        writeNamedInt(out, "state", state);

        out.writeByte(TAG_END);
    }

    private static void writeNamedInt(DataOutputStream out, String name, int value) throws IOException {
        out.writeByte(TAG_INT);
        writeString(out, name);
        out.writeInt(value);
    }

    /** NBT strings are a big-endian unsigned short length followed by modified-UTF-8 bytes. */
    private static void writeString(DataOutputStream out, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        out.writeShort(bytes.length);
        out.write(bytes);
    }
}
