package com.raster.moneycraft.desktop.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Keyboard-navigable Ledger / Account Group / Cost Centre target switcher dialog
 * ({@code report.switchTarget}, {@code F4} on Account Books, Outstandings, Cost Centres,
 * {@code GAP-W5-SWG-004}, {@code GAP-W5-SWG-005}).
 */
public final class ReportSwitchTargetDialog extends JPanel {

    public record TargetOption(
        UUID id,
        String name,
        String subtitle
    ) {
        public String displayText() {
            return subtitle == null || subtitle.isBlank() ? name : (name + " — " + subtitle);
        }
    }

    private final List<TargetOption> allOptions;
    private final List<TargetOption> filteredOptions = new ArrayList<>();
    private final JTextField searchField;
    private final DefaultListModel<String> listModel = new DefaultListModel<>();
    private final JList<String> optionList;
    private Runnable onEnterConfirm;

    public ReportSwitchTargetDialog(
        BrandSwingTheme theme,
        String promptLabel,
        List<TargetOption> options
    ) {
        super(new BorderLayout(8, 8));
        Objects.requireNonNull(theme, "theme must not be null");
        this.allOptions = options == null ? List.of() : List.copyOf(options);

        setBackground(BrandSwingTheme.WHITE);
        setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        setPreferredSize(new Dimension(520, 320));

        JLabel label = new JLabel(promptLabel == null ? "Search & Select Target [ArrowUp/Down + Enter]:" : promptLabel);
        label.setFont(theme.bodyFont(13));

        this.searchField = new JTextField(26);
        this.searchField.setFont(theme.bodyFont(13));

        JPanel top = new JPanel(new BorderLayout(4, 4));
        top.setBackground(BrandSwingTheme.WHITE);
        top.add(label, BorderLayout.NORTH);
        top.add(searchField, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        this.optionList = new JList<>(listModel);
        this.optionList.setFont(theme.bodyFont(13));
        this.optionList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        add(new JScrollPane(optionList), BorderLayout.CENTER);

        this.searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                applyFilter(searchField.getText());
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                applyFilter(searchField.getText());
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                applyFilter(searchField.getText());
            }
        });

        KeyAdapter navKeys = new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_DOWN && !filteredOptions.isEmpty()) {
                    int next = Math.min(filteredOptions.size() - 1, optionList.getSelectedIndex() + 1);
                    optionList.setSelectedIndex(next);
                    optionList.ensureIndexIsVisible(next);
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_UP && !filteredOptions.isEmpty()) {
                    int prev = Math.max(0, optionList.getSelectedIndex() - 1);
                    optionList.setSelectedIndex(prev);
                    optionList.ensureIndexIsVisible(prev);
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ENTER && onEnterConfirm != null) {
                    onEnterConfirm.run();
                    e.consume();
                }
            }
        };
        this.searchField.addKeyListener(navKeys);
        this.optionList.addKeyListener(navKeys);

        applyFilter("");
    }

    public void setOnEnterConfirm(Runnable handler) {
        this.onEnterConfirm = handler;
    }

    public void applyFilter(String rawQuery) {
        String q = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);
        filteredOptions.clear();
        listModel.clear();
        for (TargetOption opt : allOptions) {
            String hay = (opt.name() + " " + (opt.subtitle() == null ? "" : opt.subtitle())).toLowerCase(Locale.ROOT);
            if (q.isEmpty() || hay.contains(q)) {
                filteredOptions.add(opt);
                listModel.addElement(opt.displayText());
            }
        }
        if (!filteredOptions.isEmpty()) {
            optionList.setSelectedIndex(0);
        }
    }

    public TargetOption selectedOption() {
        int idx = optionList.getSelectedIndex();
        if (idx < 0 && !filteredOptions.isEmpty()) {
            idx = 0;
        }
        return idx >= 0 && idx < filteredOptions.size() ? filteredOptions.get(idx) : null;
    }

    public JTextField searchField() {
        return searchField;
    }

    public JList<String> optionList() {
        return optionList;
    }

    public List<TargetOption> filteredOptions() {
        return List.copyOf(filteredOptions);
    }
}
