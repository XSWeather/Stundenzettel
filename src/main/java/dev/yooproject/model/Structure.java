package dev.yooproject.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public record Structure(List<Group> groups, List<Project> projects, Set<Membership> memberships,
                        Set<Assignment> assignments) {

    private static final Comparator<Group> BY_GROUP_NAME = Comparator.comparing(Group::name, String.CASE_INSENSITIVE_ORDER);
    private static final Comparator<Project> BY_PROJECT_NAME = Comparator.comparing(Project::name, String.CASE_INSENSITIVE_ORDER);

    public enum Scope {
        EVERYONE, GROUP, USER
    }

    public record Group(String id, String name, String parentId) {

        public Group {
            name = name == null ? "" : name.strip();
            parentId = parentId == null ? "" : parentId;
        }
    }

    public record Project(String id, String name) {

        public Project {
            name = name == null ? "" : name.strip();
        }
    }

    public record Membership(String userId, String groupId) {
    }

    public record Assignment(String projectId, Scope scope, String target) {

        public Assignment {
            target = target == null ? "" : target;
        }
    }

    public Structure {
        groups = List.copyOf(groups);
        projects = List.copyOf(projects);
        memberships = Set.copyOf(memberships);
        assignments = Set.copyOf(assignments);
    }

    public static Structure empty() {
        return new Structure(List.of(), List.of(), Set.of(), Set.of());
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }

    public Optional<Group> group(String id) {
        return groups.stream().filter(g -> g.id().equals(id)).findFirst();
    }

    public Optional<Project> project(String id) {
        return projects.stream().filter(p -> p.id().equals(id)).findFirst();
    }

    public List<Group> childrenOf(String parentId) {
        return groups.stream().filter(g -> g.parentId().equals(parentId)).sorted(BY_GROUP_NAME).toList();
    }

    public List<Project> sortedProjects() {
        return projects.stream().sorted(BY_PROJECT_NAME).toList();
    }

    public String path(String groupId) {
        var names = new ArrayList<String>();
        var seen = new HashSet<String>();
        var id = groupId;
        while (!id.isEmpty() && seen.add(id)) {
            var group = group(id).orElse(null);
            if (group == null) {
                break;
            }
            names.add(0, group.name());
            id = group.parentId();
        }
        return String.join(" › ", names);
    }

    public Set<String> subtree(String groupId) {
        var result = new HashSet<String>();
        var queue = new ArrayDeque<String>();
        queue.add(groupId);
        while (!queue.isEmpty()) {
            var current = queue.poll();
            if (result.add(current)) {
                for (var group : groups) {
                    if (group.parentId().equals(current)) {
                        queue.add(group.id());
                    }
                }
            }
        }
        return result;
    }

    public Structure withGroup(Group group) {
        var next = new ArrayList<Group>(groups.size() + 1);
        groups.stream().filter(g -> !g.id().equals(group.id())).forEach(next::add);
        next.add(group);
        return new Structure(next, projects, memberships, assignments);
    }

    public Structure removeGroup(String id) {
        var doomed = subtree(id);
        return new Structure(
                groups.stream().filter(g -> !doomed.contains(g.id())).toList(),
                projects,
                memberships.stream().filter(m -> !doomed.contains(m.groupId())).collect(Collectors.toSet()),
                assignments.stream().filter(a -> a.scope() != Scope.GROUP || !doomed.contains(a.target()))
                        .collect(Collectors.toSet()));
    }

    public Structure withProject(Project project) {
        var next = new ArrayList<Project>(projects.size() + 1);
        projects.stream().filter(p -> !p.id().equals(project.id())).forEach(next::add);
        next.add(project);
        return new Structure(groups, next, memberships, assignments);
    }

    public Structure removeProject(String id) {
        return new Structure(groups,
                projects.stream().filter(p -> !p.id().equals(id)).toList(),
                memberships,
                assignments.stream().filter(a -> !a.projectId().equals(id)).collect(Collectors.toSet()));
    }

    public Structure withMembership(String userId, String groupId, boolean on) {
        var next = new HashSet<>(memberships);
        var link = new Membership(userId, groupId);
        if (on) {
            next.add(link);
        } else {
            next.remove(link);
        }
        return new Structure(groups, projects, next, assignments);
    }

    public Structure withAssignment(Assignment assignment, boolean on) {
        var next = new HashSet<>(assignments);
        if (on) {
            next.add(assignment);
        } else {
            next.remove(assignment);
        }
        return new Structure(groups, projects, memberships, next);
    }

    public List<Project> projectsFor(String userId) {
        var inGroups = new HashSet<String>();
        for (var membership : memberships) {
            if (membership.userId().equals(userId)) {
                var id = membership.groupId();
                while (!id.isEmpty() && inGroups.add(id)) {
                    id = group(id).map(Group::parentId).orElse("");
                }
            }
        }
        var ids = new HashSet<String>();
        for (var assignment : assignments) {
            boolean applies = switch (assignment.scope()) {
                case EVERYONE -> true;
                case GROUP -> inGroups.contains(assignment.target());
                case USER -> assignment.target().equals(userId);
            };
            if (applies) {
                ids.add(assignment.projectId());
            }
        }
        return projects.stream().filter(p -> ids.contains(p.id())).sorted(BY_PROJECT_NAME).toList();
    }

    public List<String> projectNamesFor(String userId) {
        return projectsFor(userId).stream().map(Project::name).toList();
    }
}
