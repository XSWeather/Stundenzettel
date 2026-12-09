package dev.yooproject.storage;

import dev.yooproject.model.Structure;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

public final class StructureStore {

    private static final String FILE = "structure.dat";

    private final Vault vault;

    public StructureStore(Vault vault) {
        this.vault = vault;
    }

    public Structure load() throws StorageException {
        var content = vault.read(FILE);
        if (content.isEmpty()) {
            return Structure.empty();
        }
        var groups = new ArrayList<Structure.Group>();
        var projects = new ArrayList<Structure.Project>();
        var memberships = new HashSet<Structure.Membership>();
        var assignments = new HashSet<Structure.Assignment>();
        int lineNumber = 0;
        try {
            for (var line : content.get().split("\n")) {
                lineNumber++;
                if (line.isBlank()) {
                    continue;
                }
                var f = LineCodec.split(line);
                switch (f.getFirst()) {
                    case "G" -> groups.add(new Structure.Group(f.get(1), f.get(2), f.get(3)));
                    case "P" -> projects.add(project(f));
                    case "M" -> memberships.add(new Structure.Membership(f.get(1), f.get(2)));
                    case "A" -> assignments.add(new Structure.Assignment(f.get(1),
                            Structure.Scope.valueOf(f.get(2)), f.get(3)));
                    default -> throw new IllegalStateException("unknown record " + f.getFirst());
                }
            }
        } catch (RuntimeException e) {
            throw new StorageException("error.storage.corrupt", FILE + ":" + lineNumber, e);
        }
        return new Structure(groups, projects, memberships, assignments);
    }

    public void save(Structure structure) throws IOException {
        var out = new StringBuilder(4096);
        for (var group : structure.groups()) {
            line(out, "G", group.id(), group.name(), group.parentId());
        }
        for (var p : structure.projects()) {
            var fields = new ArrayList<String>(12);
            fields.addAll(List.of("P", p.id(), p.name(), p.description(), Long.toString(p.hourBudget().toMinutes()),
                    Long.toString(p.budgetCents()), Long.toString(p.rateCents()), p.currency(),
                    p.deadline() == null ? "" : p.deadline().toString(), Boolean.toString(p.archived())));
            fields.addAll(p.aliases());
            line(out, fields.toArray(String[]::new));
        }
        for (var membership : structure.memberships()) {
            line(out, "M", membership.userId(), membership.groupId());
        }
        for (var assignment : structure.assignments()) {
            line(out, "A", assignment.projectId(), assignment.scope().name(), assignment.target());
        }
        vault.write(FILE, out.toString());
    }

    private static Structure.Project project(List<String> f) {
        if (f.size() <= 3) {
            return new Structure.Project(f.get(1), f.get(2));
        }
        var aliases = f.size() > 10 ? f.subList(10, f.size()) : List.<String>of();
        return new Structure.Project(f.get(1), f.get(2), f.get(3), Duration.ofMinutes(Long.parseLong(f.get(4))),
                Long.parseLong(f.get(5)), Long.parseLong(f.get(6)), f.get(7),
                f.get(8).isEmpty() ? null : LocalDate.parse(f.get(8)), Boolean.parseBoolean(f.get(9)), aliases);
    }

    private static void line(StringBuilder out, String... fields) {
        out.append(LineCodec.join(fields)).append('\n');
    }
}
