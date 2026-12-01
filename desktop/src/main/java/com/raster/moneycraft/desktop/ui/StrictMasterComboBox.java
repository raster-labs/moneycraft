package com.raster.moneycraft.desktop.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.border.Border;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Reusable strict master-picker combobox for MoneyCraft Java Swing Desktop (WF-MST-015, KEY-MST-016,
 * GAP-W2-SWG-005).
 *
 * <p>Provides live type-ahead filtering by Name, Alias/Code, and Badge, exact-match commit on
 * {@code Enter}/{@code Tab}/{@code FocusLost}, inline {@code Alt+C} creation and {@code Ctrl+Enter}
 * alteration dispatch, in-place label refresh when an altered master keeps the same UUID, and
 * blocking {@code Spelling Error} validation that NEVER silently accepts, clears, or reverts
 * unrecognized free text.
 */
public final class StrictMasterComboBox extends JPanel {

    public static final String CLIENT_PROP_OWNER = "mc.strictMasterComboBox";

    public record MasterOption(
        UUID id,
        String name,
        String aliasOrCode,
        String badge
    ) {
        public MasterOption {
            Objects.requireNonNull(name, "name must not be null");
        }

        public String displayText() {
            StringBuilder sb = new StringBuilder(name);
            if (aliasOrCode != null && !aliasOrCode.isBlank()) {
                sb.append(" [").append(aliasOrCode).append(']');
            }
            if (badge != null && !badge.isBlank()) {
                sb.append(" \u2014 ").append(badge);
            }
            return sb.toString();
        }
    }

    public record SpellingErrorEvent(
        String masterLabel,
        String invalidText,
        StrictMasterComboBox source
    ) {
    }

    private final String masterLabel;
    private final boolean allowPrimaryOrBlank;
    private final JTextField editorField;
    private final JLabel spellingErrorLabel;
    private final DefaultListModel<MasterOption> filteredModel;
    private final JList<MasterOption> popupList;
    private final JPopupMenu dropdownPopup;
    private final Border defaultEditorBorder;
    private final Border errorEditorBorder;

    private final List<MasterOption> allOptions = new ArrayList<>();
    private final List<MasterOption> filteredOptions = new ArrayList<>();
    private MasterOption selectedOption;
    private boolean spellingErrorActive;
    private String lastSpellingErrorMessage = "";
    private boolean programmaticTextUpdate;
    private boolean suppressFocusValidation;
    private boolean allowBlankWhenUnpopulated;

    private Consumer<String> onInlineCreateRequested;
    private Consumer<MasterOption> onInlineAlterRequested;
    private Consumer<MasterOption> onSelectionChanged;
    private Consumer<SpellingErrorEvent> onSpellingError;
    private Runnable onDirtyChange;

    public StrictMasterComboBox(BrandSwingTheme theme, String masterLabel, boolean allowPrimaryOrBlank) {
        super(new BorderLayout(0, 2));
        Objects.requireNonNull(theme, "theme must not be null");
        this.masterLabel = Objects.requireNonNull(masterLabel, "masterLabel must not be null");
        this.allowPrimaryOrBlank = allowPrimaryOrBlank;
        setOpaque(false);

        this.editorField = new JTextField(18);
        this.editorField.setFont(theme.bodyFont(13));
        this.editorField.setFocusTraversalKeysEnabled(false);
        this.editorField.putClientProperty(CLIENT_PROP_OWNER, this);
        this.defaultEditorBorder = editorField.getBorder();
        this.errorEditorBorder = BorderFactory.createLineBorder(BrandSwingTheme.ERROR, 2);

        this.spellingErrorLabel = new JLabel(" ");
        this.spellingErrorLabel.setFont(theme.bodyFont(11));
        this.spellingErrorLabel.setForeground(BrandSwingTheme.ERROR);
        this.spellingErrorLabel.setVisible(false);

        this.filteredModel = new DefaultListModel<>();
        this.popupList = new JList<>(filteredModel);
        this.popupList.setFont(theme.bodyFont(12));
        this.popupList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.popupList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                JList<?> list,
                Object value,
                int index,
                boolean isSelected,
                boolean cellHasFocus
            ) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof MasterOption opt) {
                    setText(opt.displayText());
                }
                return this;
            }
        });
        this.popupList.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                MasterOption clicked = popupList.getSelectedValue();
                if (clicked != null) {
                    selectOptionInternal(clicked, true);
                    hideDropdownPopup();
                }
            }
        });

        this.dropdownPopup = new JPopupMenu();
        this.dropdownPopup.setFocusable(false);
        JScrollPane scroll = new JScrollPane(popupList);
        scroll.setPreferredSize(new Dimension(280, 140));
        this.dropdownPopup.add(scroll);

        add(editorField, BorderLayout.CENTER);
        add(spellingErrorLabel, BorderLayout.SOUTH);

        installEditorListeners();
    }

    private void installEditorListeners() {
        editorField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                onEditorTextChanged();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                onEditorTextChanged();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                onEditorTextChanged();
            }
        });

        editorField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                handleEditorKeyPressed(e);
            }
        });

        editorField.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                if (suppressFocusValidation) {
                    return;
                }
                Component opposite = e.getOppositeComponent();
                if (opposite != null && (opposite == popupList || javax.swing.SwingUtilities.isDescendingFrom(opposite, dropdownPopup))) {
                    return;
                }
                hideDropdownPopup();
                suppressFocusValidation = true;
                try {
                    commitOrBlockSpellingError(true);
                } finally {
                    suppressFocusValidation = false;
                }
            }
        });
    }

    public void handleEditorKeyPressed(KeyEvent e) {
        if (e == null || e.isConsumed()) {
            return;
        }
        int kc = e.getKeyCode();
        if (kc == KeyEvent.VK_C && e.isAltDown() && !e.isControlDown()) {
            e.consume();
            triggerInlineCreate();
            return;
        }
        if (kc == KeyEvent.VK_ENTER && e.isControlDown() && !e.isAltDown()) {
            e.consume();
            triggerInlineAlter();
            return;
        }
        if (kc == KeyEvent.VK_DOWN) {
            if (!dropdownPopup.isVisible()) {
                refreshFilter(editorField.getText(), true);
            }
            movePopupSelection(1);
            e.consume();
            return;
        }
        if (kc == KeyEvent.VK_UP) {
            movePopupSelection(-1);
            e.consume();
            return;
        }
        if (kc == KeyEvent.VK_HOME && dropdownPopup.isVisible() && filteredModel.size() > 0) {
            popupList.setSelectedIndex(0);
            popupList.ensureIndexIsVisible(0);
            e.consume();
            return;
        }
        if (kc == KeyEvent.VK_END && dropdownPopup.isVisible() && filteredModel.size() > 0) {
            int last = filteredModel.size() - 1;
            popupList.setSelectedIndex(last);
            popupList.ensureIndexIsVisible(last);
            e.consume();
            return;
        }
        if (kc == KeyEvent.VK_ESCAPE) {
            if (dropdownPopup.isVisible()) {
                hideDropdownPopup();
                e.consume();
                return;
            }
            if (spellingErrorActive) {
                clearSpellingError();
                editorField.selectAll();
                e.consume();
            }
            return;
        }
        if (kc == KeyEvent.VK_TAB && (e.getModifiersEx() & InputEvent.SHIFT_DOWN_MASK) != 0) {
            hideDropdownPopup();
            e.consume();
            editorField.transferFocusBackward();
            return;
        }
        if ((kc == KeyEvent.VK_ENTER || kc == KeyEvent.VK_TAB) && !e.isControlDown() && !e.isAltDown()) {
            e.consume();
            boolean valid = commitOrBlockSpellingError(true);
            if (valid) {
                hideDropdownPopup();
                editorField.transferFocus();
            }
        }
    }

    public boolean commitOnEnter() {
        boolean valid = commitOrBlockSpellingError(true);
        if (valid) {
            hideDropdownPopup();
        }
        return valid;
    }

    public boolean commitOnTab() {
        boolean valid = commitOrBlockSpellingError(true);
        if (valid) {
            hideDropdownPopup();
        }
        return valid;
    }

    public boolean commitOnFocusLost() {
        hideDropdownPopup();
        return commitOrBlockSpellingError(false);
    }

    public boolean validateStrictBeforeSubmit() {
        return commitOrBlockSpellingError(true);
    }

    /**
     * Resolves typed text strictly against loaded {@link #allOptions}; blocks with Spelling Error
     * if zero options match (NEVER silently accepts, clears, or reverts invalid free text).
     */
    private boolean commitOrBlockSpellingError(boolean notifyCallback) {
        String raw = editorField.getText();
        String trimmed = raw == null ? "" : raw.trim();

        if (trimmed.isEmpty()) {
            if (allowPrimaryOrBlank || (allowBlankWhenUnpopulated && allOptions.isEmpty())) {
                selectedOption = null;
                clearSpellingError();
                if (onSelectionChanged != null) {
                    onSelectionChanged.accept(null);
                }
                return true;
            }
            if (allOptions.isEmpty()) {
                raiseSpellingError(trimmed, notifyCallback);
                return false;
            }
            raiseSpellingError("(blank)", notifyCallback);
            return false;
        }

        if (allowPrimaryOrBlank && "Primary".equalsIgnoreCase(trimmed)) {
            Optional<MasterOption> primaryOpt = findExactMatch("Primary");
            selectedOption = primaryOpt.orElse(null);
            clearSpellingError();
            if (onSelectionChanged != null) {
                onSelectionChanged.accept(selectedOption);
            }
            return true;
        }

        Optional<MasterOption> exact = findExactMatch(trimmed);
        if (exact.isPresent()) {
            selectOptionInternal(exact.get(), false);
            return true;
        }

        refreshFilter(trimmed, false);
        if (!filteredOptions.isEmpty()) {
            int idx = popupList.getSelectedIndex();
            MasterOption candidate = (idx >= 0 && idx < filteredOptions.size())
                ? filteredOptions.get(idx)
                : filteredOptions.get(0);
            selectOptionInternal(candidate, false);
            return true;
        }

        // ZERO matches -> BLOCK with Spelling Error! Keep user text intact (never clear or revert!).
        raiseSpellingError(trimmed, notifyCallback);
        return false;
    }

    private void raiseSpellingError(String invalidText, boolean notifyCallback) {
        this.selectedOption = null;
        this.spellingErrorActive = true;
        this.lastSpellingErrorMessage = "Spelling Error: '" + invalidText
            + "' does not exist in List of " + masterLabel
            + ". Press Alt+C to create or Esc to re-enter.";
        this.spellingErrorLabel.setText(lastSpellingErrorMessage);
        this.spellingErrorLabel.setVisible(true);
        this.editorField.setBorder(errorEditorBorder);
        revalidate();
        repaint();
        if (notifyCallback && onSpellingError != null) {
            onSpellingError.accept(new SpellingErrorEvent(masterLabel, invalidText, this));
        }
    }

    public void clearSpellingError() {
        this.spellingErrorActive = false;
        this.lastSpellingErrorMessage = "";
        this.spellingErrorLabel.setText(" ");
        this.spellingErrorLabel.setVisible(false);
        this.editorField.setBorder(defaultEditorBorder);
        revalidate();
        repaint();
    }

    public void triggerInlineCreate() {
        suppressFocusValidation = true;
        try {
            hideDropdownPopup();
            if (onInlineCreateRequested != null) {
                onInlineCreateRequested.accept(editorField.getText().trim());
            }
        } finally {
            suppressFocusValidation = false;
        }
    }

    public void triggerInlineAlter() {
        MasterOption target = resolveCurrentTargetForAlter().orElse(null);
        if (target == null || target.id() == null) {
            return;
        }
        suppressFocusValidation = true;
        try {
            hideDropdownPopup();
            if (onInlineAlterRequested != null) {
                onInlineAlterRequested.accept(target);
            }
        } finally {
            suppressFocusValidation = false;
        }
    }

    public Optional<MasterOption> resolveCurrentTargetForAlter() {
        if (selectedOption != null && selectedOption.id() != null) {
            return Optional.of(selectedOption);
        }
        String text = editorField.getText() == null ? "" : editorField.getText().trim();
        if (!text.isEmpty()) {
            Optional<MasterOption> exact = findExactMatch(text);
            if (exact.isPresent() && exact.get().id() != null) {
                return exact;
            }
        }
        if (isDropdownPopupVisible()) {
            int idx = popupList.getSelectedIndex();
            if (idx >= 0 && idx < filteredOptions.size() && filteredOptions.get(idx).id() != null) {
                return Optional.of(filteredOptions.get(idx));
            }
        }
        return Optional.empty();
    }

    public void setOptions(List<MasterOption> options) {
        UUID prevId = selectedOption != null ? selectedOption.id() : null;
        String prevText = editorField.getText();
        allOptions.clear();
        if (options != null) {
            allOptions.addAll(options);
        }
        if (prevId != null) {
            for (MasterOption opt : allOptions) {
                if (prevId.equals(opt.id())) {
                    selectOptionSilently(opt);
                    refreshFilter(opt.name(), false);
                    return;
                }
            }
        }
        if (prevText != null && !prevText.isBlank()) {
            Optional<MasterOption> exact = findExactMatch(prevText.trim());
            exact.ifPresent(this::selectOptionSilently);
        }
        refreshFilter(editorField.getText(), false);
    }

    public List<MasterOption> options() {
        return Collections.unmodifiableList(allOptions);
    }

    public List<MasterOption> filteredOptions() {
        return Collections.unmodifiableList(filteredOptions);
    }

    public void addOrUpdateAndSelect(MasterOption option) {
        Objects.requireNonNull(option, "option must not be null");
        boolean replaced = false;
        for (int i = 0; i < allOptions.size(); i++) {
            if (option.id() != null && option.id().equals(allOptions.get(i).id())) {
                allOptions.set(i, option);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            allOptions.add(option);
        }
        selectOptionInternal(option, true);
    }

    /**
     * Refreshes an altered master's visible label in-place even when its {@link UUID} is unchanged
     * (WF-MST-017, GAP-W2-SWG-004).
     */
    public void updateOptionInPlace(UUID id, String newName, String newAlias, String newBadge) {
        if (id == null || newName == null) {
            return;
        }
        MasterOption updated = new MasterOption(id, newName, newAlias, newBadge);
        boolean found = false;
        for (int i = 0; i < allOptions.size(); i++) {
            if (id.equals(allOptions.get(i).id())) {
                allOptions.set(i, updated);
                found = true;
                break;
            }
        }
        if (!found) {
            allOptions.add(updated);
        }
        if (selectedOption != null && id.equals(selectedOption.id())) {
            selectOptionSilently(updated);
            clearSpellingError();
            if (onSelectionChanged != null) {
                onSelectionChanged.accept(updated);
            }
        }
        refreshFilter(editorField.getText(), false);
    }

    public void setSelectedById(UUID id) {
        if (id == null) {
            clearSelectionSilently();
            return;
        }
        for (MasterOption opt : allOptions) {
            if (id.equals(opt.id())) {
                selectOptionSilently(opt);
                clearSpellingError();
                return;
            }
        }
    }

    public void setSelectedByName(String name) {
        if (name == null || name.isBlank()) {
            clearSelectionSilently();
            return;
        }
        Optional<MasterOption> exact = findExactMatch(name.trim());
        if (exact.isPresent()) {
            selectOptionSilently(exact.get());
            clearSpellingError();
            return;
        }
        programmaticTextUpdate = true;
        try {
            selectedOption = null;
            editorField.setText(name.trim());
        } finally {
            programmaticTextUpdate = false;
        }
    }

    public void clearSelectionSilently() {
        programmaticTextUpdate = true;
        try {
            selectedOption = null;
            editorField.setText("");
            clearSpellingError();
        } finally {
            programmaticTextUpdate = false;
        }
    }

    private void selectOptionSilently(MasterOption option) {
        programmaticTextUpdate = true;
        try {
            this.selectedOption = option;
            this.editorField.setText(option == null ? "" : option.name());
        } finally {
            programmaticTextUpdate = false;
        }
    }

    private void selectOptionInternal(MasterOption option, boolean notifyDirty) {
        selectOptionSilently(option);
        clearSpellingError();
        if (onSelectionChanged != null) {
            onSelectionChanged.accept(option);
        }
        if (notifyDirty && onDirtyChange != null) {
            onDirtyChange.run();
        }
    }

    private void onEditorTextChanged() {
        if (programmaticTextUpdate) {
            return;
        }
        String text = editorField.getText().trim();
        if (selectedOption != null && !selectedOption.name().equalsIgnoreCase(text)) {
            selectedOption = null;
        }
        if (spellingErrorActive) {
            clearSpellingError();
        }
        refreshFilter(text, editorField.isShowing() && editorField.hasFocus());
        if (onDirtyChange != null) {
            onDirtyChange.run();
        }
    }

    private void refreshFilter(String query, boolean showPopupIfShowing) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<MasterOption> prefixMatches = new ArrayList<>();
        List<MasterOption> containsMatches = new ArrayList<>();
        for (MasterOption opt : allOptions) {
            String lowerName = opt.name().toLowerCase(Locale.ROOT);
            String lowerAlias = opt.aliasOrCode() == null ? "" : opt.aliasOrCode().toLowerCase(Locale.ROOT);
            String lowerBadge = opt.badge() == null ? "" : opt.badge().toLowerCase(Locale.ROOT);
            if (needle.isEmpty() || lowerName.startsWith(needle) || lowerAlias.startsWith(needle)) {
                prefixMatches.add(opt);
            } else if (lowerName.contains(needle) || lowerAlias.contains(needle) || lowerBadge.contains(needle)) {
                containsMatches.add(opt);
            }
        }
        filteredOptions.clear();
        filteredOptions.addAll(prefixMatches);
        filteredOptions.addAll(containsMatches);

        filteredModel.clear();
        for (MasterOption opt : filteredOptions) {
            filteredModel.addElement(opt);
        }
        if (!filteredOptions.isEmpty()) {
            popupList.setSelectedIndex(0);
        }
        if (showPopupIfShowing && editorField.isShowing()) {
            if (!filteredOptions.isEmpty()) {
                dropdownPopup.show(editorField, 0, editorField.getHeight());
            } else {
                hideDropdownPopup();
            }
        }
    }

    private Optional<MasterOption> findExactMatch(String needle) {
        if (needle == null || needle.isBlank()) {
            return Optional.empty();
        }
        for (MasterOption opt : allOptions) {
            if (opt.name().equalsIgnoreCase(needle)) {
                return Optional.of(opt);
            }
        }
        for (MasterOption opt : allOptions) {
            if (opt.aliasOrCode() != null && opt.aliasOrCode().equalsIgnoreCase(needle)) {
                return Optional.of(opt);
            }
        }
        return Optional.empty();
    }

    private void movePopupSelection(int delta) {
        int size = filteredModel.size();
        if (size <= 0) {
            return;
        }
        int cur = popupList.getSelectedIndex();
        int next = cur < 0 ? 0 : Math.max(0, Math.min(size - 1, cur + delta));
        popupList.setSelectedIndex(next);
        popupList.ensureIndexIsVisible(next);
    }

    public void hideDropdownPopup() {
        if (dropdownPopup.isVisible()) {
            dropdownPopup.setVisible(false);
        }
    }

    public boolean isDropdownPopupVisible() {
        return dropdownPopup.isVisible();
    }

    public static StrictMasterComboBox findOwner(Component comp) {
        Component cur = comp;
        while (cur != null) {
            if (cur instanceof StrictMasterComboBox box) {
                return box;
            }
            if (cur instanceof javax.swing.JComponent jc) {
                Object prop = jc.getClientProperty(CLIENT_PROP_OWNER);
                if (prop instanceof StrictMasterComboBox box) {
                    return box;
                }
            }
            cur = cur.getParent();
        }
        return null;
    }

    public JTextField editorField() {
        return editorField;
    }

    public JLabel spellingErrorLabel() {
        return spellingErrorLabel;
    }

    public String masterLabel() {
        return masterLabel;
    }

    public boolean isAllowPrimaryOrBlank() {
        return allowPrimaryOrBlank;
    }

    public MasterOption selectedOption() {
        return selectedOption;
    }

    public UUID selectedId() {
        return selectedOption != null ? selectedOption.id() : null;
    }

    public String selectedName() {
        return selectedOption != null ? selectedOption.name() : "";
    }

    public String text() {
        return editorField.getText();
    }

    public boolean isSpellingErrorActive() {
        return spellingErrorActive;
    }

    public String lastSpellingErrorMessage() {
        return lastSpellingErrorMessage;
    }

    public void setAllowBlankWhenUnpopulated(boolean allowBlankWhenUnpopulated) {
        this.allowBlankWhenUnpopulated = allowBlankWhenUnpopulated;
    }

    public void setOnInlineCreateRequested(Consumer<String> onInlineCreateRequested) {
        this.onInlineCreateRequested = onInlineCreateRequested;
    }

    public void setOnInlineAlterRequested(Consumer<MasterOption> onInlineAlterRequested) {
        this.onInlineAlterRequested = onInlineAlterRequested;
    }

    public void setOnSelectionChanged(Consumer<MasterOption> onSelectionChanged) {
        this.onSelectionChanged = onSelectionChanged;
    }

    public void setOnSpellingError(Consumer<SpellingErrorEvent> onSpellingError) {
        this.onSpellingError = onSpellingError;
    }

    public void setOnDirtyChange(Runnable onDirtyChange) {
        this.onDirtyChange = onDirtyChange;
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        editorField.setEnabled(enabled);
        if (!enabled) {
            hideDropdownPopup();
        }
    }
}
