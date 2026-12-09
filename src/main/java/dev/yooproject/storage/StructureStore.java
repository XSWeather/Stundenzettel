package dev.yooproject.storage;

import dev.yooproject.model.Structure;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;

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
                    case "P" -> projects.add(new Structure.Project(f.get(1), f.get(2)));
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
        for (var project : structure.projects()) {
            line(out, "P", project.id(), project.name());
        }
        for (var membership : structure.memberships()) {
            line(out, "M", membership.userId(), membership.groupId());
        }
        for (var assignment : structure.assignments()) {
            line(out, "A", assignment.projectId(), assignment.scope().name(), assignment.target());
        }
        vault.write(FILE, out.toString());
    }

    private static void line(StringBuilder out, String... fields) {
        out.append(LineCodec.join(fields)).append('\n');
    }
}
