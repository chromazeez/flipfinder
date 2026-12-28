package flipfinder;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Reads Hypixel's item_bytes field: base64, then gzip, then NBT.
 * Returns the internal item id (e.g. "HYPERION") so listings and sales
 * can be matched even though only one of them includes a display name.
 */
public final class NbtItem {
    private NbtItem() {}

    /** Returns the internal item id, or null if the data can't be read. */
    public static String internalId(String base64) {
        try {
            byte[] gz = Base64.getDecoder().decode(base64);
            DataInputStream in = new DataInputStream(new BufferedInputStream(
                    new GZIPInputStream(new ByteArrayInputStream(gz))));
            if (in.readUnsignedByte() != 10) return null; // root must be a compound
            in.readUTF();                                 // root name (usually empty)
            Map<String, Object> root = readCompound(in);

            if (!(root.get("i") instanceof List<?> items) || items.isEmpty()) return null;
            if (!(items.get(0) instanceof Map<?, ?> item)) return null;
            if (!(item.get("tag") instanceof Map<?, ?> tag)) return null;
            if (!(tag.get("ExtraAttributes") instanceof Map<?, ?> extra)) return null;
            return extra.get("id") instanceof String id ? id : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static Object readPayload(DataInputStream in, int type) throws IOException {
        switch (type) {
            case 1: return in.readByte();
            case 2: return in.readShort();
            case 3: return in.readInt();
            case 4: return in.readLong();
            case 5: return in.readFloat();
            case 6: return in.readDouble();
            case 7: {
                byte[] b = new byte[in.readInt()];
                in.readFully(b);
                return b;
            }
            case 8: return in.readUTF();
            case 9: {
                int elemType = in.readUnsignedByte();
                int len = in.readInt();
                List<Object> list = new ArrayList<>(len);
                for (int k = 0; k < len; k++) list.add(readPayload(in, elemType));
                return list;
            }
            case 10: return readCompound(in);
            case 11: {
                int[] a = new int[in.readInt()];
                for (int k = 0; k < a.length; k++) a[k] = in.readInt();
                return a;
            }
            case 12: {
                long[] a = new long[in.readInt()];
                for (int k = 0; k < a.length; k++) a[k] = in.readLong();
                return a;
            }
            default:
                throw new IOException("Unknown NBT tag type " + type);
        }
    }

    private static Map<String, Object> readCompound(DataInputStream in) throws IOException {
        Map<String, Object> map = new HashMap<>();
        while (true) {
            int type = in.readUnsignedByte();
            if (type == 0) return map; // end of compound
            String name = in.readUTF();
            map.put(name, readPayload(in, type));
        }
    }
}
