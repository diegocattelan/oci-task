package software.sunnyday.oci.task;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.tasks.config.BaseRepositoryEditor;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.Consumer;
import org.jetbrains.annotations.NotNull;

import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.ScrollPaneConstants;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

final class OciTaskRepositoryEditor extends BaseRepositoryEditor<OciTaskRepository> {
    private JBTextField module;
    private JComboBox<CustomViewOption> customView;
    private JBTextField listHeaders;
    private JBTextField idField;
    private JBTextField summaryField;
    private JBTextField descriptionField;
    private JBTextField stateField;
    private JBTextField closedValues;
    private JBTextField detailUrlTemplate;
    private JBTextField timeModule;
    private JBTextField timeUserId;
    private JBTextField timeName;
    private JBTextField timeType;
    private String selectedCustomViewId = "";
    private boolean customViewsLoaded;
    private boolean loadingCustomViews;

    OciTaskRepositoryEditor(
            @NotNull Project project,
            @NotNull OciTaskRepository repository,
            @NotNull Consumer<? super OciTaskRepository> changeListener
    ) {
        super(project, repository, changeListener);
    }

    @Override
    protected JComponent createCustomPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        module = addField(panel, 0, "Modulo issue", myRepository.getModule(), "Issues");
        customView = addCustomViewField(panel, 1);
        listHeaders = addField(panel, 2, "List headers", myRepository.getListHeaders(), "lbl_issue_number,issues_title,cf_2125");
        idField = addField(panel, 3, "Campo ID", myRepository.getIdField(), "lbl_issue_number");
        summaryField = addField(panel, 4, "Campo titolo", myRepository.getSummaryField(), "issues_title");
        descriptionField = addField(panel, 5, "Campo descrizione", myRepository.getDescriptionField(), "cf_acf_rtf_2123");
        stateField = addField(panel, 6, "Campo stato", myRepository.getStateField(), "cf_2125");
        closedValues = addField(panel, 7, "Stati chiusi", myRepository.getClosedValues(), "Done,Canceled");
        detailUrlTemplate = addField(panel, 8, "URL dettaglio", myRepository.getDetailUrlTemplate(), "https://.../{recordId}");
        timeModule = addField(panel, 9, "Modulo tempi", myRepository.getTimeModule(), "GreenTimeControl");
        timeUserId = addField(panel, 10, "Utente tempi", myRepository.getTimeUserId(), "vuoto = currentUser.id");
        timeName = addField(panel, 11, "Oggetto tempi", myRepository.getTimeName(), "Sviluppo");
        timeType = addField(panel, 12, "Tipo tempi", myRepository.getTimeType(), "Non rendicontare");

        GridBagConstraints spacerConstraints = new GridBagConstraints();
        spacerConstraints.gridx = 0;
        spacerConstraints.gridy = 13;
        spacerConstraints.gridwidth = 2;
        spacerConstraints.weighty = 1.0;
        spacerConstraints.fill = GridBagConstraints.VERTICAL;
        panel.add(new JPanel(), spacerConstraints);

        JBScrollPane scrollPane = new JBScrollPane(panel);
        scrollPane.setBorder(null);
        scrollPane.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.getVerticalScrollBar().setUnitIncrement(12);
        return scrollPane;
    }

    @Override
    public void apply() {
        applyOciFields();
        super.apply();
        applyOciFields();
    }

    private void applyOciFields() {
        myRepository.setModule(text(module));
        selectedCustomViewId = customViewId();
        myRepository.setCustomView(selectedCustomViewId);
        myRepository.setCustomViewLabel(customViewLabel());
        myRepository.setListHeaders(text(listHeaders));
        myRepository.setIdField(text(idField));
        myRepository.setSummaryField(text(summaryField));
        myRepository.setDescriptionField(text(descriptionField));
        myRepository.setStateField(text(stateField));
        myRepository.setClosedValues(text(closedValues));
        myRepository.setDetailUrlTemplate(text(detailUrlTemplate));
        myRepository.setTimeModule(text(timeModule));
        myRepository.setTimeUserId(text(timeUserId));
        myRepository.setTimeName(text(timeName));
        myRepository.setTimeType(text(timeType));
    }

    private JComboBox<CustomViewOption> addCustomViewField(JPanel panel, int row) {
        GridBagConstraints labelConstraints = new GridBagConstraints();
        labelConstraints.gridx = 0;
        labelConstraints.gridy = row;
        labelConstraints.anchor = GridBagConstraints.WEST;
        labelConstraints.insets = new Insets(4, 0, 4, 8);
        panel.add(new JLabel("Custom view"), labelConstraints);

        JComboBox<CustomViewOption> combo = new JComboBox<>();
        combo.setEditable(false);
        selectedCustomViewId = myRepository.getCustomView();
        combo.addItem(CustomViewOption.none());
        if (!selectedCustomViewId.isBlank()) {
            combo.addItem(new CustomViewOption(selectedCustomViewId, initialCustomViewLabel()));
            combo.setSelectedIndex(1);
        }
        combo.addActionListener(event -> {
            if (!loadingCustomViews) {
                selectedCustomViewId = customViewId();
                myRepository.setCustomView(selectedCustomViewId);
                myRepository.setCustomViewLabel(customViewLabel());
            }
        });
        combo.addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent event) {
                loadCustomViews(combo);
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent event) {
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent event) {
            }
        });
        installListener(combo);

        JPanel fieldPanel = new JPanel(new GridBagLayout());
        GridBagConstraints comboConstraints = new GridBagConstraints();
        comboConstraints.gridx = 0;
        comboConstraints.gridy = 0;
        comboConstraints.weightx = 1.0;
        comboConstraints.fill = GridBagConstraints.HORIZONTAL;
        fieldPanel.add(combo, comboConstraints);

        GridBagConstraints fieldConstraints = new GridBagConstraints();
        fieldConstraints.gridx = 1;
        fieldConstraints.gridy = row;
        fieldConstraints.weightx = 1.0;
        fieldConstraints.fill = GridBagConstraints.HORIZONTAL;
        fieldConstraints.insets = new Insets(4, 0, 4, 0);
        panel.add(fieldPanel, fieldConstraints);
        return combo;
    }

    private void loadCustomViews(JComboBox<CustomViewOption> combo) {
        if (customViewsLoaded || loadingCustomViews) {
            return;
        }
        loadingCustomViews = true;
        String selected = selectedCustomViewId;
        myRepository.setUrl(myURLText.getText().trim());
        myRepository.setUsername(myUserNameText.getText().trim());
        myRepository.setPassword(myPasswordText.getText());
        myRepository.setModule(text(module));
        try {
            combo.removeAllItems();
            combo.addItem(CustomViewOption.none());
            for (OciCustomView view : myRepository.customViews()) {
                combo.addItem(new CustomViewOption(view.id(), view.label()));
            }
            selectCustomView(combo, selected);
            selectedCustomViewId = selected;
            myRepository.setCustomView(selectedCustomViewId);
            myRepository.setCustomViewLabel(customViewLabel());
            customViewsLoaded = true;
        } catch (Exception e) {
            selectCustomView(combo, selected);
            selectedCustomViewId = selected;
            myRepository.setCustomView(selectedCustomViewId);
            myRepository.setCustomViewLabel(customViewLabel());
            Messages.showErrorDialog(myProject, e.getMessage(), "OCI Custom Views");
        } finally {
            loadingCustomViews = false;
        }
    }

    private static void selectCustomView(JComboBox<CustomViewOption> combo, String id) {
        for (int i = 0; i < combo.getItemCount(); i++) {
            CustomViewOption option = combo.getItemAt(i);
            if (option.id().equals(id)) {
                combo.setSelectedIndex(i);
                return;
            }
        }
        if (id != null && !id.isBlank()) {
            combo.addItem(new CustomViewOption(id, "ID " + id));
            combo.setSelectedIndex(combo.getItemCount() - 1);
        } else {
            combo.setSelectedIndex(0);
        }
    }

    private String customViewId() {
        Object selected = customView == null ? null : customView.getSelectedItem();
        String id = selected instanceof CustomViewOption option ? option.id() : "";
        return id == null ? "" : id;
    }

    private String customViewLabel() {
        Object selected = customView == null ? null : customView.getSelectedItem();
        String label = selected instanceof CustomViewOption option ? option.label() : "";
        return label == null || label.isBlank() || customViewId().isBlank() ? "" : label;
    }

    private String initialCustomViewLabel() {
        String label = myRepository.getCustomViewLabel();
        return label.isBlank() ? "ID " + selectedCustomViewId : label;
    }

    private JBTextField addField(JPanel panel, int row, String label, String value, String placeholder) {
        GridBagConstraints labelConstraints = new GridBagConstraints();
        labelConstraints.gridx = 0;
        labelConstraints.gridy = row;
        labelConstraints.anchor = GridBagConstraints.WEST;
        labelConstraints.insets = new Insets(4, 0, 4, 8);
        panel.add(new JLabel(label), labelConstraints);

        JBTextField field = new JBTextField(value);
        field.getEmptyText().setText(placeholder);
        installListener(field);

        GridBagConstraints fieldConstraints = new GridBagConstraints();
        fieldConstraints.gridx = 1;
        fieldConstraints.gridy = row;
        fieldConstraints.weightx = 1.0;
        fieldConstraints.fill = GridBagConstraints.HORIZONTAL;
        fieldConstraints.insets = new Insets(4, 0, 4, 0);
        panel.add(field, fieldConstraints);
        return field;
    }

    private static String text(JBTextField field) {
        return field == null ? "" : field.getText().trim();
    }

    private record CustomViewOption(String id, String label) {
        static CustomViewOption none() {
            return new CustomViewOption("", "Default");
        }

        @Override
        public String toString() {
            return id == null || id.isBlank() ? label : label + " (" + id + ")";
        }
    }
}
