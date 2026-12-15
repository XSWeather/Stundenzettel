package dev.yooproject.storage;

import dev.yooproject.model.LeaveDecision;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Encrypted list of vacation decisions ({@code leave.dat}). */
public final class LeaveStore {

    private static final String FILE = "leave.dat";
    private final Vault vault;

    public LeaveStore(Vault vault) {
        this.vault = vault;
    }

    public List<LeaveDecision> load() throws StorageException {
        var content = vault.read(FILE);
        var result = new ArrayList<LeaveDecision>();
        if (content.isEmpty()) {
            return result;
        }
        int lineNumber = 0;
        try {
            for (var line : content.get().split("\n")) {
                lineNumber++;
                if (line.isBlank()) {
                    continue;
                }
                var f = LineCodec.split(line);
                result.add(new LeaveDecision(f.get(1), f.get(2), LocalDate.parse(f.get(3)), LocalDate.parse(f.get(4)),
                        Integer.parseInt(f.get(5)), Boolean.parseBoolean(f.get(6)), f.get(7), f.get(8),
                        Instant.ofEpochMilli(Long.parseLong(f.get(9))), Boolean.parseBoolean(f.get(10))));
            }
        } catch (RuntimeException e) {
            throw new StorageException("error.storage.corrupt", FILE + ":" + lineNumber, e);
        }
        return result;
    }

    public void save(List<LeaveDecision> decisions) throws IOException {
        var out = new StringBuilder();
        for (var d : decisions) {
            out.append(LineCodec.join("L", d.id(), d.userId(), d.from().toString(), d.to().toString(),
                    Integer.toString(d.days()), Boolean.toString(d.approved()), d.comment(), d.decidedBy(),
                    Long.toString(d.decidedAt().toEpochMilli()), Boolean.toString(d.seen()))).append('\n');
        }
        vault.write(FILE, out.toString());
    }
}
