package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.Structure;
import dev.yooproject.model.User;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.ListSelectionModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.TreeSelectionEvent;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

final class StructurePage extends Page {

    private static final String EMPTY = "empty";
    private static final String GROUP = "group";
    private static final String PROJECT = "project";

    private record Entry(String id, String label) {

        @Override
        public String toString() {
            return label;
        }
    }

    private final AppContext context;
    private final Toaster toaster;
    private final DefaultTreeModel treeModel = new DefaultTreeModel(new DefaultMutableTreeNode(""));
    private final JTree tree = new JTree(treeModel);
    private final JList<Entry> projectList = new JList<>();
    private final FluentButton newGroupButton = new FluentButton(I18n.t("structure.newGroup"),
            new Glyph(Glyph.Kind.PLUS, 14), FluentButton.Kind.PRIMARY);
    private final FluentButton subGroupButton = new FluentButton(I18n.t("structure.subGroup"), FluentButton.Kind.STANDARD);
    private final FluentButton editGroupButton = new FluentButton(I18n.t("structure.rename"), FluentButton.Kind.STANDARD);
    private final FluentButton removeGroupButton = new FluentButton(I18n.t("common.delete"), FluentButton.Kind.DANGER);
    private final FluentButton newProjectButton = new FluentButton(I18n.t("structure.newProject"),
            new Glyph(Glyph.Kind.PLUS, 14), FluentButton.Kind.PRIMARY);
    private final FluentButton editProjectButton = new FluentButton(I18n.t("project.edit"), FluentButton.Kind.STANDARD);
    private final FluentButton removeProjectButton = new FluentButton(I18n.t("common.delete"), FluentButton.Kind.DANGER);
    private final JLabel groupTitle = new JLabel();
    private final JLabel groupPath = new JLabel();
    private final Checks members = new Checks();
    private final Checks groupProjects = new Checks();
    private final JLabel projectTitle = new JLabel();
    private final JCheckBox everyone = new JCheckBox();
    private final Checks projectGroups = new Checks();
    private final Checks projectUsers = new Checks();
    private final CardLayout cards = new CardLayout();
    private final JPanel details = Theme.panel(cards);
    private String groupId;
    private String projectId;
    private boolean updating;

    StructurePage(AppContext context, Toaster toaster) {
        super(new BorderLayout(0, 16));
        this.context = context;
        this.toaster = toaster;

        var title = new JLabel(I18n.t("structure.title"));
        title.setFont(Theme.TITLE);
        var subtitle = new JLabel(I18n.t("structure.subtitle"));
        subtitle.setFont(Theme.BODY);
        subtitle.setForeground(Theme.TEXT_SECONDARY);
        var titles = Theme.panel(new BorderLayout(0, 4));
        titles.add(title, BorderLayout.NORTH);
        titles.add(subtitle, BorderLayout.SOUTH);
        add(titles, BorderLayout.NORTH);

        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        tree.addTreeSelectionListener(this::treeChanged);
        projectList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        projectList.addListSelectionListener(this::projectChanged);

        newGroupButton.addActionListener(e -> createGroup(""));
        subGroupButton.addActionListener(e -> createGroup(groupId));
        editGroupButton.addActionListener(e -> editGroup());
        removeGroupButton.addActionListener(e -> removeGroup());
        newProjectButton.addActionListener(e -> createProject());
        editProjectButton.addActionListener(e -> editProject());
        removeProjectButton.addActionListener(e -> removeProject());
        everyone.addActionListener(e -> {
            var id = projectId;
            if (!updating && id != null) {
                var on = everyone.isSelected();
                change(s -> s.withAssignment(new Structure.Assignment(id, Structure.Scope.EVERYONE, ""), on));
            }
        });

        var groupsCard = new Card(new BorderLayout(0, 12));
        groupsCard.add(top(I18n.t("structure.groups"), newGroupButton, subGroupButton, editGroupButton,
                removeGroupButton), BorderLayout.NORTH);
        groupsCard.add(scroll(tree), BorderLayout.CENTER);

        var projectsCard = new Card(new BorderLayout(0, 12));
        projectsCard.add(top(I18n.t("structure.projects"), newProjectButton, editProjectButton,
                removeProjectButton), BorderLayout.NORTH);
        projectsCard.add(scroll(projectList), BorderLayout.CENTER);

        var left = Theme.panel(new GridLayout(2, 1, 0, 16));
        left.add(groupsCard);
        left.add(projectsCard);

        groupTitle.setFont(Theme.SUBTITLE);
        groupTitle.setForeground(Theme.TEXT);
        groupPath.setFont(Theme.CAPTION);
        groupPath.setForeground(Theme.TEXT_SECONDARY);
        var groupHead = Theme.panel(new BorderLayout(0, 2));
        groupHead.add(groupTitle, BorderLayout.NORTH);
        groupHead.add(groupPath, BorderLayout.SOUTH);
        var groupBody = Theme.panel(new GridLayout(1, 2, 16, 0));
        groupBody.add(column(I18n.t("structure.members"), scroll(members)));
        groupBody.add(column(I18n.t("structure.groupProjects"), scroll(groupProjects)));
        var groupHint = new JLabel(I18n.t("structure.groupHint"));
        groupHint.setFont(Theme.CAPTION);
        groupHint.setForeground(Theme.TEXT_SECONDARY);
        var groupDetail = new Card(new BorderLayout(0, 14));
        groupDetail.add(groupHead, BorderLayout.NORTH);
        groupDetail.add(groupBody, BorderLayout.CENTER);
        groupDetail.add(groupHint, BorderLayout.SOUTH);

        projectTitle.setFont(Theme.SUBTITLE);
        projectTitle.setForeground(Theme.TEXT);
        everyone.setOpaque(false);
        everyone.setFont(Theme.BODY_STRONG);
        everyone.setText(I18n.t("structure.everyone"));
        var projectHead = Theme.panel(new BorderLayout(0, 10));
        projectHead.add(projectTitle, BorderLayout.NORTH);
        projectHead.add(everyone, BorderLayout.SOUTH);
        var projectBody = Theme.panel(new GridLayout(1, 2, 16, 0));
        projectBody.add(column(I18n.t("structure.groups"), scroll(projectGroups)));
        projectBody.add(column(I18n.t("structure.users"), scroll(projectUsers)));
        var projectDetail = new Card(new BorderLayout(0, 14));
        projectDetail.add(projectHead, BorderLayout.NORTH);
        projectDetail.add(projectBody, BorderLayout.CENTER);

        var placeholder = new Card(new BorderLayout());
        var pick = new JLabel(I18n.t("structure.pick"));
        pick.setFont(Theme.BODY);
        pick.setForeground(Theme.TEXT_SECONDARY);
        pick.setHorizontalAlignment(JLabel.CENTER);
        placeholder.add(pick, BorderLayout.CENTER);

        details.add(placeholder, EMPTY);
        details.add(groupDetail, GROUP);
        details.add(projectDetail, PROJECT);

        var body = Theme.panel(new GridLayout(1, 2, 16, 0));
        body.add(left);
        body.add(details);
        add(body, BorderLayout.CENTER);
        updateButtons();
    }

    @Override
    void activated() {
        refresh();
    }

    private void refresh() {
        updating = true;
        try {
            rebuildTree();
            rebuildProjects();
        } finally {
            updating = false;
        }
        showDetails();
        updateButtons();
    }

    private void rebuildTree() {
        var root = new DefaultMutableTreeNode("");
        addChildren(root, context.structure(), "");
        treeModel.setRoot(root);
        for (int row = 0; row < tree.getRowCount(); row++) {
            tree.expandRow(row);
        }
        var node = groupId == null ? null : find(root, groupId);
        if (node == null) {
            groupId = null;
            tree.clearSelection();
        } else {
            tree.setSelectionPath(new TreePath(node.getPath()));
        }
    }

    private void rebuildProjects() {
        var entries = context.structure().sortedProjects().stream()
                .map(p -> new Entry(p.id(), p.archived() ? p.name() + "  · " + I18n.t("project.archived") : p.name()))
                .toList();
        projectList.setListData(entries.toArray(Entry[]::new));
        projectList.clearSelection();
        if (projectId != null) {
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).id().equals(projectId)) {
                    projectList.setSelectedIndex(i);
                    return;
                }
            }
            projectId = null;
        }
    }

    private static void addChildren(DefaultMutableTreeNode parent, Structure structure, String parentId) {
        for (var group : structure.childrenOf(parentId)) {
            var node = new DefaultMutableTreeNode(new Entry(group.id(), group.name()));
            parent.add(node);
            addChildren(node, structure, group.id());
        }
    }

    private static DefaultMutableTreeNode find(DefaultMutableTreeNode root, String id) {
        var nodes = root.depthFirstEnumeration();
        while (nodes.hasMoreElements()) {
            var node = (DefaultMutableTreeNode) nodes.nextElement();
            if (node.getUserObject() instanceof Entry entry && entry.id().equals(id)) {
                return node;
            }
        }
        return null;
    }

    private void treeChanged(TreeSelectionEvent event) {
        if (updating) {
            return;
        }
        var node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
        groupId = node != null && node.getUserObject() instanceof Entry entry ? entry.id() : null;
        if (groupId != null) {
            projectId = null;
            projectList.clearSelection();
        }
        showDetails();
        updateButtons();
    }

    private void projectChanged(ListSelectionEvent event) {
        if (updating || event.getValueIsAdjusting()) {
            return;
        }
        var entry = projectList.getSelectedValue();
        projectId = entry == null ? null : entry.id();
        if (projectId != null) {
            groupId = null;
            tree.clearSelection();
        }
        showDetails();
        updateButtons();
    }

    private void showDetails() {
        var structure = context.structure();
        if (groupId != null && structure.group(groupId).isPresent()) {
            renderGroup(structure);
            cards.show(details, GROUP);
        } else if (projectId != null && structure.project(projectId).isPresent()) {
            renderProject(structure);
            cards.show(details, PROJECT);
        } else {
            cards.show(details, EMPTY);
        }
    }

    private void renderGroup(Structure structure) {
        var id = groupId;
        var group = structure.group(id).orElseThrow();
        groupTitle.setText(group.name());
        groupPath.setText(structure.path(id));
        members.fill(context.auth().users(), this::userLabel,
                user -> structure.memberships().contains(new Structure.Membership(user.id(), id)),
                (user, on) -> change(s -> s.withMembership(user.id(), id, on)));
        groupProjects.fill(structure.sortedProjects(), Structure.Project::name,
                project -> structure.assignments().contains(
                        new Structure.Assignment(project.id(), Structure.Scope.GROUP, id)),
                (project, on) -> change(s -> s.withAssignment(
                        new Structure.Assignment(project.id(), Structure.Scope.GROUP, id), on)));
    }

    private void renderProject(Structure structure) {
        var id = projectId;
        var project = structure.project(id).orElseThrow();
        projectTitle.setText(project.name() + budgetSummary(project));
        everyone.setSelected(structure.assignments().contains(
                new Structure.Assignment(id, Structure.Scope.EVERYONE, "")));
        var groups = structure.groups().stream()
                .sorted(Comparator.<Structure.Group, String>comparing(g -> structure.path(g.id()),
                        String.CASE_INSENSITIVE_ORDER))
                .toList();
        projectGroups.fill(groups, g -> structure.path(g.id()),
                g -> structure.assignments().contains(new Structure.Assignment(id, Structure.Scope.GROUP, g.id())),
                (g, on) -> change(s -> s.withAssignment(new Structure.Assignment(id, Structure.Scope.GROUP, g.id()), on)));
        projectUsers.fill(context.auth().users(), this::userLabel,
                user -> structure.assignments().contains(new Structure.Assignment(id, Structure.Scope.USER, user.id())),
                (user, on) -> change(s -> s.withAssignment(new Structure.Assignment(id, Structure.Scope.USER, user.id()), on)));
    }

    private static String budgetSummary(Structure.Project p) {
        var parts = new java.util.ArrayList<String>();
        if (p.hasHourBudget()) {
            parts.add(dev.yooproject.model.Durations.format(p.hourBudget()) + " h");
        }
        if (p.hasMoneyBudget()) {
            parts.add(dev.yooproject.service.ProjectBudgets.money(p.budgetCents(), p.currency(), I18n.locale()));
        }
        return parts.isEmpty() ? "" : "  ·  " + I18n.t("project.budget") + ": " + String.join(" / ", parts);
    }

    private String userLabel(User user) {
        return user.active() ? user.displayName() : user.displayName() + " · " + I18n.t("team.inactive");
    }

    private void change(UnaryOperator<Structure> edit) {
        try {
            context.updateStructure(edit.apply(context.structure()));
        } catch (IOException e) {
            toaster.show(Dialogs.Tone.ERROR, I18n.t("error.save.title"), Dialogs.error(e));
        }
        refresh();
    }

    private void updateButtons() {
        boolean group = groupId != null;
        boolean project = projectId != null;
        subGroupButton.setEnabled(group);
        editGroupButton.setEnabled(group);
        removeGroupButton.setEnabled(group);
        editProjectButton.setEnabled(project);
        removeProjectButton.setEnabled(project);
    }

    private void createGroup(String parentId) {
        new NameDialog(this, I18n.t("structure.newGroup"), "").open().ifPresent(name -> {
            var group = new Structure.Group(Structure.newId(), name, parentId);
            groupId = group.id();
            projectId = null;
            change(s -> s.withGroup(group));
        });
    }

    private void editGroup() {
        var id = groupId;
        var group = id == null ? null : context.structure().group(id).orElse(null);
        if (group == null) {
            return;
        }
        new NameDialog(this, I18n.t("structure.rename"), group.name()).open().ifPresent(name ->
                change(s -> s.withGroup(new Structure.Group(id, name, group.parentId()))));
    }

    private void removeGroup() {
        var id = groupId;
        var group = id == null ? null : context.structure().group(id).orElse(null);
        if (group == null || !Dialogs.confirm(this, I18n.t("structure.deleteGroup"),
                I18n.t("structure.deleteGroupText", group.name()), I18n.t("common.delete"), true)) {
            return;
        }
        groupId = null;
        change(s -> s.removeGroup(id));
    }

    private void createProject() {
        new ProjectDialog(this, context.structure(), null).open().ifPresent(project -> {
            groupId = null;
            projectId = project.id();
            change(s -> s.withProject(project));
        });
    }

    private void editProject() {
        var id = projectId;
        var project = id == null ? null : context.structure().project(id).orElse(null);
        if (project == null) {
            return;
        }
        new ProjectDialog(this, context.structure(), project).open().ifPresent(next -> change(s -> s.withProject(next)));
    }

    private void removeProject() {
        var id = projectId;
        var project = id == null ? null : context.structure().project(id).orElse(null);
        if (project == null || !Dialogs.confirm(this, I18n.t("structure.deleteProject"),
                I18n.t("structure.deleteProjectText", project.name()), I18n.t("common.delete"), true)) {
            return;
        }
        projectId = null;
        change(s -> s.removeProject(id));
    }

    private static JScrollPane scroll(Component view) {
        var pane = new JScrollPane(view);
        pane.setBorder(BorderFactory.createLineBorder(Theme.STROKE));
        return pane;
    }

    private static JComponent column(String title, JComponent body) {
        var label = new JLabel(title);
        label.setFont(Theme.BODY_STRONG);
        label.setForeground(Theme.TEXT_SECONDARY);
        var panel = Theme.panel(new BorderLayout(0, 8));
        panel.add(label, BorderLayout.NORTH);
        panel.add(body, BorderLayout.CENTER);
        return panel;
    }

    private static JComponent top(String title, FluentButton... buttons) {
        var label = new JLabel(title);
        label.setFont(Theme.SUBTITLE);
        label.setForeground(Theme.TEXT);
        var row = Theme.panel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        for (var button : buttons) {
            row.add(button);
        }
        var panel = Theme.panel(new BorderLayout(0, 10));
        panel.add(label, BorderLayout.NORTH);
        panel.add(row, BorderLayout.SOUTH);
        return panel;
    }

    private static final class Checks extends JPanel {

        Checks() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setOpaque(false);
        }

        <T> void fill(List<T> items, Function<T, String> label, Predicate<T> checked,
                      BiConsumer<T, Boolean> onChange) {
            removeAll();
            for (var item : items) {
                var box = new JCheckBox(label.apply(item), checked.test(item));
                box.setOpaque(false);
                box.addActionListener(e -> onChange.accept(item, box.isSelected()));
                add(box);
            }
            revalidate();
            repaint();
        }
    }

    private static final class NameDialog extends FormDialog<String> {

        private final JTextField name;

        NameDialog(Component parent, String title, String initial) {
            super(parent, title, I18n.t("common.save"));
            name = new JTextField(initial, 24);
            name.getDocument().addDocumentListener(new DocumentListener() {
                @Override
                public void insertUpdate(DocumentEvent e) {
                    revalidateInput();
                }

                @Override
                public void removeUpdate(DocumentEvent e) {
                    revalidateInput();
                }

                @Override
                public void changedUpdate(DocumentEvent e) {
                    revalidateInput();
                }
            });
            build(new Form().row(I18n.t("structure.name"), name));
        }

        @Override
        protected String collect() {
            return name.getText().strip();
        }

        @Override
        protected void validate(String value) {
            if (value.isEmpty()) {
                throw new IllegalArgumentException("structure.nameRequired");
            }
        }
    }
}
