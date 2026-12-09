package dev.yooproject.model;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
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

    public static final int MAX_NAME = 80;

    public record Group(String id, String name, String parentId) {

        public Group {
            name = Text.plain(name, MAX_NAME);
            parentId = parentId == null ? "" : parentId;
        }
    }

    /**
     * A project with an optional budget.
     *
     * @param hourBudget   how many hours may be spent in total, {@link Duration#ZERO} means no limit
     * @param budgetCents  money budget in the smallest currency unit, 0 means no limit
     * @param rateCents    hourly rate used to turn hours into cost, 0 means hours are not priced
     * @param currency     ISO 4217 code, e.g. EUR
     * @param deadline     planned end, may be {@code null}
     * @param archived     archived projects are no longer offered for new time entries
     * @param aliases      earlier names, so time booked before a rename still counts
     */
    public record Project(String id, String name, String description, Duration hourBudget, long budgetCents,
                          long rateCents, String currency, LocalDate deadline, boolean archived, List<String> aliases) {

        public static final long MAX_HOURS = 1_000_000;
        public static final long MAX_CENTS = 1_000_000_000_000L;
        public static final long MAX_RATE_CENTS = 10_000_000L;
        private static final int MAX_ALIASES = 20;

        public Project {
            Objects.requireNonNull(id, "id");
            name = Text.plain(name, MAX_NAME);
            description = Text.multiline(description, 1000);
            hourBudget = hourBudget == null || hourBudget.isNegative() ? Duration.ZERO : hourBudget;
            if (hourBudget.toHours() > MAX_HOURS) {
                throw new IllegalArgumentException("error.project.hours");
            }
            if (budgetCents < 0 || budgetCents > MAX_CENTS) {
                throw new IllegalArgumentException("error.project.budget");
            }
            if (rateCents < 0 || rateCents > MAX_RATE_CENTS) {
                throw new IllegalArgumentException("error.project.rate");
            }
            currency = normalizeCurrency(currency);
            var cleaned = new ArrayList<String>();
            if (aliases != null) {
                for (var alias : aliases) {
                    var a = Text.plain(alias, TimeEntry.MAX_PROJECT);
                    if (!a.isEmpty() && !a.equalsIgnoreCase(name) && cleaned.stream().noneMatch(a::equalsIgnoreCase)
                            && cleaned.size() < MAX_ALIASES) {
                        cleaned.add(a);
                    }
                }
            }
            aliases = List.copyOf(cleaned);
        }

        public Project(String id, String name) {
            this(id, name, "", Duration.ZERO, 0, 0, "EUR", null, false, List.of());
        }

        public static String normalizeCurrency(String code) {
            var value = code == null ? "" : code.strip().toUpperCase(Locale.ROOT);
            if (!value.matches("[A-Z]{3}")) {
                return "EUR";
            }
            try {
                Currency.getInstance(value);
                return value;
            } catch (IllegalArgumentException e) {
                return "EUR";
            }
        }

        public boolean hasHourBudget() {
            return !hourBudget.isZero();
        }

        public boolean hasMoneyBudget() {
            return budgetCents > 0;
        }

        public boolean isPriced() {
            return rateCents > 0;
        }

        /** Hours that the money budget buys at the hourly rate, or zero if either is missing. */
        public Duration hoursFromMoney() {
            if (!hasMoneyBudget() || !isPriced()) {
                return Duration.ZERO;
            }
            return Duration.ofMinutes(Math.multiplyExact(budgetCents, 60L) / rateCents);
        }

        /** The stricter of both limits, in hours; zero when the project has no limit at all. */
        public Duration effectiveHourLimit() {
            var fromMoney = hoursFromMoney();
            if (!hasHourBudget()) {
                return fromMoney;
            }
            if (fromMoney.isZero()) {
                return hourBudget;
            }
            return hourBudget.compareTo(fromMoney) <= 0 ? hourBudget : fromMoney;
        }

        public boolean matches(String entryProject) {
            if (entryProject == null || entryProject.isEmpty()) {
                return false;
            }
            if (entryProject.equalsIgnoreCase(name)) {
                return true;
            }
            for (var alias : aliases) {
                if (alias.equalsIgnoreCase(entryProject)) {
                    return true;
                }
            }
            return false;
        }

        public Project renamed(String newName) {
            var clean = Text.plain(newName, MAX_NAME);
            if (clean.equals(name)) {
                return this;
            }
            var next = new ArrayList<>(aliases);
            next.add(0, name);
            return new Project(id, clean, description, hourBudget, budgetCents, rateCents, currency, deadline, archived, next);
        }

        public Project withBudget(String newDescription, Duration hours, long budget, long rate, String code,
                                  LocalDate end, boolean isArchived) {
            return new Project(id, name, newDescription, hours, budget, rate, code, end, isArchived, aliases);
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
        return projects.stream().filter(p -> ids.contains(p.id()) && !p.archived()).sorted(BY_PROJECT_NAME).toList();
    }

    public Optional<Project> projectByName(String name) {
        if (name == null || name.isEmpty()) {
            return Optional.empty();
        }
        return projects.stream().filter(p -> p.name().equalsIgnoreCase(name)).findFirst()
                .or(() -> projects.stream().filter(p -> p.matches(name)).findFirst());
    }

    public boolean nameTaken(String name, String exceptId) {
        return projects.stream().anyMatch(p -> !p.id().equals(exceptId) && p.name().equalsIgnoreCase(name.strip()));
    }

    public List<String> projectNamesFor(String userId) {
        return projectsFor(userId).stream().map(Project::name).toList();
    }
}
