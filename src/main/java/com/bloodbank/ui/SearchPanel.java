/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/GUIForms/JPanel.java to edit this template
 */
package com.bloodbank.ui;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableModel;

/**
 *
 * @author Gaurav
 */
public class SearchPanel extends javax.swing.JPanel {

    /**
     * Creates new form SearchPanel
     */
        private boolean searched = false;   // becomes true after the first search

    public SearchPanel() {
        initComponents();
        tblSearchResults.setDefaultEditor(Object.class, null);   // the table is read-only
        tblSearchResults.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tblSearchResults.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showSelectedDonor();
            }
        });
        lblSelectedDonor.setText("None Selected");
    }

    /** Called when the page is shown: repeats the last search so the table is up to date. */
    public void refreshResults() {
        if (searched) {
            runSearch(false);
        }
    }

    // ---------------------------------------------------------------- search

    private void runSearch(boolean showEmptyMessage) {
        boolean anyGroup = cmbSearchBloodGroup.getSelectedIndex() == 0;
        final String selected = cmbSearchBloodGroup.getSelectedItem().toString();
        List<String> groups = null;
        if (!anyGroup) {
            groups = chkCompatible.isSelected() ? BloodCompatibility.donorsFor(selected) : List.of(selected);
        }
        final String city = txtSearchCity.getText().trim();
        final String area = txtSearchArea.getText().trim();
        final String pincode = txtSearchPincode.getText().trim();
        if (!pincode.isEmpty() && !pincode.matches("\\d{6}")) {
            UiUtil.warn(this, "Pincode must be exactly 6 digits.");
            return;
        }

        try {
            List<Donor> donors = new DonorDAO().search(groups, city, area, pincode);
            final LocalDate today = LocalDate.now();
            if (chkEligibleOnly.isSelected()) {
                donors.removeIf(d -> !Eligibility.isEligible(d.lastDonation, today));
            }

            // Best matches first: same area, then the exact blood group, then eligible donors, then by name.
            final boolean areaGiven = !area.isEmpty();
            donors.sort((a, b) -> {
                int c = Boolean.compare(areaGiven && !a.area.equalsIgnoreCase(area),
                                        areaGiven && !b.area.equalsIgnoreCase(area));
                if (c != 0) {
                    return c;
                }
                c = Boolean.compare(!anyGroup && !a.bloodGroup.equals(selected),
                                    !anyGroup && !b.bloodGroup.equals(selected));
                if (c != 0) {
                    return c;
                }
                c = Boolean.compare(!Eligibility.isEligible(a.lastDonation, today),
                                    !Eligibility.isEligible(b.lastDonation, today));
                if (c != 0) {
                    return c;
                }
                return a.name.compareToIgnoreCase(b.name);
            });

            DefaultTableModel model = (DefaultTableModel) tblSearchResults.getModel();
            model.setRowCount(0);
            for (Donor d : donors) {
                model.addRow(new Object[]{d.id, d.name, d.age, d.gender, d.bloodGroup, d.phone, d.city,
                    d.area, d.address, d.pincode, d.totalUnits,
                    d.lastDonation == null ? "-" : d.lastDonation.toString(),
                    Eligibility.label(d.lastDonation, today)});
            }
            searched = true;
            if (donors.isEmpty() && showEmptyMessage) {
                UiUtil.info(this, "No donors found for these search details.");
            }
        } catch (SQLException ex) {
            UiUtil.dbError(this, ex);
        }
    }

    private void resetSearch() {
        cmbSearchBloodGroup.setSelectedIndex(0);
        txtSearchCity.setText("");
        txtSearchArea.setText("");
        txtSearchPincode.setText("");
        chkCompatible.setSelected(false);
        chkEligibleOnly.setSelected(false);
        ((DefaultTableModel) tblSearchResults.getModel()).setRowCount(0);
        txtDonationDate.setText("");
        txtDonationUnits.setText("");
        searched = false;
    }

    // ------------------------------------------------------ selected donor

    /** ID of the donor selected in the table, or -1 if none is selected. */
    private int selectedDonorId() {
        int viewRow = tblSearchResults.getSelectedRow();
        if (viewRow < 0) {
            return -1;
        }
        int row = tblSearchResults.convertRowIndexToModel(viewRow);
        return Integer.parseInt(tblSearchResults.getModel().getValueAt(row, 0).toString());
    }

    private void showSelectedDonor() {
        int id = selectedDonorId();
        if (id < 0) {
            lblSelectedDonor.setText("None Selected");
            return;
        }
        int row = tblSearchResults.convertRowIndexToModel(tblSearchResults.getSelectedRow());
        TableModel model = tblSearchResults.getModel();
        lblSelectedDonor.setText(id + " - " + model.getValueAt(row, 1) + " (" + model.getValueAt(row, 4) + ")");
        if (txtDonationDate.getText().trim().isEmpty()) {
            txtDonationDate.setText(LocalDate.now().toString());
        }
        if (txtDonationUnits.getText().trim().isEmpty()) {
            txtDonationUnits.setText("1");
        }
    }

    // ------------------------------------------------ record / update / delete

    private void recordDonation() {
        int id = selectedDonorId();
        if (id < 0) {
            UiUtil.warn(this, "Select a donor in the table first.");
            return;
        }
        LocalDate date;
        try {
            date = LocalDate.parse(txtDonationDate.getText().trim());
        } catch (DateTimeParseException ex) {
            UiUtil.warn(this, "Enter the donation date as yyyy-MM-dd, for example " + LocalDate.now() + ".");
            return;
        }
        if (date.isAfter(LocalDate.now())) {
            UiUtil.warn(this, "The donation date cannot be in the future.");
            return;
        }
        int units = Validator.parseUnits(txtDonationUnits.getText());
        if (units < 0) {
            UiUtil.warn(this, "Units must be a whole number from 1 to " + Validator.MAX_UNITS + ".");
            return;
        }

        try {
            DonorDAO dao = new DonorDAO();
            Donor d = dao.getDonor(id);
            if (d == null) {
                UiUtil.warn(this, "This donor no longer exists.");
                runSearch(false);
                return;
            }
            if (!Eligibility.isEligible(d.lastDonation, date)) {
                boolean go = UiUtil.confirm(this, d.name + " last donated on " + d.lastDonation
                        + " and can donate again from " + Eligibility.nextEligibleDate(d.lastDonation)
                        + ".\nRecord this donation anyway?");
                if (!go) {
                    return;
                }
            }
            dao.recordDonation(id, units, date);
            UiUtil.info(this, units + " unit(s) of " + d.bloodGroup + " recorded for " + d.name + ".");
            txtDonationDate.setText("");
            txtDonationUnits.setText("");
            runSearch(false);
        } catch (SQLException ex) {
            UiUtil.dbError(this, ex);
        }
    }

    private void updateDonor() {
        int id = selectedDonorId();
        if (id < 0) {
            UiUtil.warn(this, "Select a donor in the table first.");
            return;
        }
        try {
            DonorDAO dao = new DonorDAO();
            Donor d = dao.getDonor(id);
            if (d == null) {
                UiUtil.warn(this, "This donor no longer exists.");
                runSearch(false);
                return;
            }

            JTextField fName = new JTextField(d.name, 20);
            JTextField fAge = new JTextField(String.valueOf(d.age));
            JComboBox<String> fGender = new JComboBox<>(new String[]{"Male", "Female", "Other"});
            fGender.setSelectedItem(d.gender);
            JTextField fPhone = new JTextField(d.phone);
            JTextField fCity = new JTextField(d.city);
            JTextField fArea = new JTextField(d.area);
            JTextField fPincode = new JTextField(d.pincode);
            JTextField fAddress = new JTextField(d.address == null ? "" : d.address);
            Object[] form = {"Name", fName, "Age", fAge, "Gender", fGender, "Phone", fPhone,
                "City", fCity, "Area", fArea, "Pincode", fPincode, "Address", fAddress,
                "Blood group (cannot be changed)", new JLabel(d.bloodGroup)};

            while (true) {
                int answer = JOptionPane.showConfirmDialog(this, form, "Update donor " + id,
                        JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
                if (answer != JOptionPane.OK_OPTION) {
                    return;
                }
                String name = fName.getText().trim();
                String ageText = fAge.getText().trim();
                String phone = fPhone.getText().trim();
                String city = fCity.getText().trim();
                String area = fArea.getText().trim();
                String pincode = fPincode.getText().trim();
                String address = fAddress.getText().trim();

                String error = Validator.donorError(name, ageText, phone, city, area, pincode);
                if (error == null && address.length() > 200) {
                    error = "Address is too long (200 characters maximum).";
                }
                if (error == null && dao.phoneExists(phone, id)) {
                    error = "Another donor already has this phone number.";
                }
                if (error != null) {
                    UiUtil.warn(this, error);
                    continue;   // show the same dialog again with what was typed
                }

                d.name = name;
                d.age = Integer.parseInt(ageText);
                d.gender = fGender.getSelectedItem().toString();
                d.phone = phone;
                d.city = city;
                d.area = area;
                d.pincode = pincode;
                d.address = address;
                dao.updateDonor(d);
                UiUtil.info(this, "Donor details updated.");
                runSearch(false);
                return;
            }
        } catch (SQLException ex) {
            UiUtil.dbError(this, ex);
        }
    }

    private void deleteDonor() {
        int id = selectedDonorId();
        if (id < 0) {
            UiUtil.warn(this, "Select a donor in the table first.");
            return;
        }
        if (!UiUtil.confirm(this, "Delete donor " + lblSelectedDonor.getText() + "?\n"
                + "Their donation records will be removed. Blood already added to stock stays in stock.")) {
            return;
        }
        try {
            new DonorDAO().deleteDonor(id);
            UiUtil.info(this, "Donor deleted.");
            runSearch(false);
        } catch (SQLException ex) {
            UiUtil.dbError(this, ex);
        }
    }

    /**
     * This method is called from within the constructor to initialize the form.
     * WARNING: Do NOT modify this code. The content of this method is always
     * regenerated by the Form Editor.
     */
    @SuppressWarnings("unchecked")
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        pnlCriteria = new javax.swing.JPanel();
        jLabel1 = new javax.swing.JLabel();
        cmbSearchBloodGroup = new javax.swing.JComboBox<>();
        jLabel2 = new javax.swing.JLabel();
        txtSearchCity = new javax.swing.JTextField();
        txtSearchArea = new javax.swing.JTextField();
        txtSearchPincode = new javax.swing.JTextField();
        jLabel3 = new javax.swing.JLabel();
        jLabel4 = new javax.swing.JLabel();
        chkCompatible = new javax.swing.JCheckBox();
        chkEligibleOnly = new javax.swing.JCheckBox();
        btnSearch = new javax.swing.JButton();
        btnResetSearch = new javax.swing.JButton();
        scrollResults = new javax.swing.JScrollPane();
        tblSearchResults = new javax.swing.JTable();
        pnlActions = new javax.swing.JPanel();
        jLabel5 = new javax.swing.JLabel();
        lblSelectedDonor = new javax.swing.JLabel();
        jLabel6 = new javax.swing.JLabel();
        txtDonationDate = new javax.swing.JTextField();
        jLabel7 = new javax.swing.JLabel();
        txtDonationUnits = new javax.swing.JTextField();
        btnRecordDonation = new javax.swing.JButton();
        btnUpdateDonor = new javax.swing.JButton();
        btnDeleteDonor = new javax.swing.JButton();

        setBackground(new java.awt.Color(242, 244, 246));

        pnlCriteria.setBackground(new java.awt.Color(255, 255, 255));
        pnlCriteria.setBorder(javax.swing.BorderFactory.createLineBorder(new java.awt.Color(227, 230, 234)));

        jLabel1.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        jLabel1.setText("Blood Group Needed");
        jLabel1.setCursor(new java.awt.Cursor(java.awt.Cursor.DEFAULT_CURSOR));

        cmbSearchBloodGroup.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        cmbSearchBloodGroup.setModel(new javax.swing.DefaultComboBoxModel<>(new String[] { "Select", "A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-" }));
        cmbSearchBloodGroup.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                cmbSearchBloodGroupActionPerformed(evt);
            }
        });

        jLabel2.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        jLabel2.setText("City");

        txtSearchCity.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        txtSearchCity.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                txtSearchCityActionPerformed(evt);
            }
        });

        txtSearchArea.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        txtSearchArea.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                txtSearchAreaActionPerformed(evt);
            }
        });

        txtSearchPincode.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        txtSearchPincode.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                txtSearchPincodeActionPerformed(evt);
            }
        });

        jLabel3.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        jLabel3.setText("Pincode");

        jLabel4.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        jLabel4.setText("Area");

        chkCompatible.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        chkCompatible.setText("Include Compatible groups");
        chkCompatible.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                chkCompatibleActionPerformed(evt);
            }
        });

        chkEligibleOnly.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        chkEligibleOnly.setText("Eligible Donors only");
        chkEligibleOnly.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                chkEligibleOnlyActionPerformed(evt);
            }
        });

        btnSearch.setBackground(new java.awt.Color(220, 53, 69));
        btnSearch.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        btnSearch.setForeground(new java.awt.Color(255, 255, 255));
        btnSearch.setText("Search");
        btnSearch.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnSearchActionPerformed(evt);
            }
        });

        btnResetSearch.setBackground(new java.awt.Color(227, 229, 233));
        btnResetSearch.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        btnResetSearch.setText("Reset");
        btnResetSearch.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnResetSearchActionPerformed(evt);
            }
        });

        javax.swing.GroupLayout pnlCriteriaLayout = new javax.swing.GroupLayout(pnlCriteria);
        pnlCriteria.setLayout(pnlCriteriaLayout);
        pnlCriteriaLayout.setHorizontalGroup(
            pnlCriteriaLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(pnlCriteriaLayout.createSequentialGroup()
                .addGap(22, 22, 22)
                .addGroup(pnlCriteriaLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(pnlCriteriaLayout.createSequentialGroup()
                        .addGroup(pnlCriteriaLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addGroup(pnlCriteriaLayout.createSequentialGroup()
                                .addComponent(chkCompatible)
                                .addGap(18, 18, 18)
                                .addComponent(chkEligibleOnly))
                            .addGroup(pnlCriteriaLayout.createSequentialGroup()
                                .addComponent(btnSearch)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                .addComponent(btnResetSearch)))
                        .addContainerGap(javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
                    .addGroup(pnlCriteriaLayout.createSequentialGroup()
                        .addGroup(pnlCriteriaLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.TRAILING)
                            .addGroup(pnlCriteriaLayout.createSequentialGroup()
                                .addComponent(jLabel1)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                .addComponent(cmbSearchBloodGroup, javax.swing.GroupLayout.PREFERRED_SIZE, 261, javax.swing.GroupLayout.PREFERRED_SIZE))
                            .addGroup(pnlCriteriaLayout.createSequentialGroup()
                                .addComponent(jLabel4)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                .addComponent(txtSearchArea, javax.swing.GroupLayout.PREFERRED_SIZE, 262, javax.swing.GroupLayout.PREFERRED_SIZE)))
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                        .addGroup(pnlCriteriaLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.TRAILING)
                            .addComponent(jLabel2)
                            .addComponent(jLabel3))
                        .addGap(18, 18, 18)
                        .addGroup(pnlCriteriaLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
                            .addComponent(txtSearchCity)
                            .addComponent(txtSearchPincode, javax.swing.GroupLayout.PREFERRED_SIZE, 261, javax.swing.GroupLayout.PREFERRED_SIZE))
                        .addGap(75, 75, 75))))
        );
        pnlCriteriaLayout.setVerticalGroup(
            pnlCriteriaLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(pnlCriteriaLayout.createSequentialGroup()
                .addContainerGap()
                .addGroup(pnlCriteriaLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(jLabel1)
                    .addComponent(cmbSearchBloodGroup, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(jLabel2)
                    .addComponent(txtSearchCity, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addGroup(pnlCriteriaLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(txtSearchArea, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(txtSearchPincode, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(jLabel3)
                    .addComponent(jLabel4))
                .addGap(12, 12, 12)
                .addGroup(pnlCriteriaLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(chkCompatible)
                    .addComponent(chkEligibleOnly))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addGroup(pnlCriteriaLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(btnSearch)
                    .addComponent(btnResetSearch))
                .addContainerGap(javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
        );

        tblSearchResults.setFont(new java.awt.Font("Segoe UI", 0, 14)); // NOI18N
        tblSearchResults.setModel(new javax.swing.table.DefaultTableModel(
            new Object [][] {
                {null, null, null, null, null, null, null, null, null, null, null, null, null},
                {null, null, null, null, null, null, null, null, null, null, null, null, null},
                {null, null, null, null, null, null, null, null, null, null, null, null, null},
                {null, null, null, null, null, null, null, null, null, null, null, null, null}
            },
            new String [] {
                "ID", "Name", "Age", "Gender", "Blood Group", "Phone", "City", "Area", "Address", "Pincode", "Units", "Last Donation", "Eligible"
            }
        ));
        scrollResults.setViewportView(tblSearchResults);

        pnlActions.setBackground(new java.awt.Color(255, 255, 255));
        pnlActions.setPreferredSize(new java.awt.Dimension(870, 130));

        jLabel5.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        jLabel5.setText("Selected Donor");

        lblSelectedDonor.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        lblSelectedDonor.setText("None Selected");

        jLabel6.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        jLabel6.setText("Donation Date");

        txtDonationDate.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        txtDonationDate.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                txtDonationDateActionPerformed(evt);
            }
        });

        jLabel7.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        jLabel7.setText("Units");

        txtDonationUnits.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        txtDonationUnits.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                txtDonationUnitsActionPerformed(evt);
            }
        });

        btnRecordDonation.setBackground(new java.awt.Color(220, 53, 69));
        btnRecordDonation.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        btnRecordDonation.setForeground(new java.awt.Color(255, 255, 255));
        btnRecordDonation.setText("Record Donation");
        btnRecordDonation.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnRecordDonationActionPerformed(evt);
            }
        });

        btnUpdateDonor.setBackground(new java.awt.Color(227, 229, 233));
        btnUpdateDonor.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        btnUpdateDonor.setText("Update Donor");
        btnUpdateDonor.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnUpdateDonorActionPerformed(evt);
            }
        });

        btnDeleteDonor.setBackground(new java.awt.Color(167, 29, 42));
        btnDeleteDonor.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        btnDeleteDonor.setForeground(new java.awt.Color(255, 255, 255));
        btnDeleteDonor.setText("Delete Donor");
        btnDeleteDonor.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnDeleteDonorActionPerformed(evt);
            }
        });

        javax.swing.GroupLayout pnlActionsLayout = new javax.swing.GroupLayout(pnlActions);
        pnlActions.setLayout(pnlActionsLayout);
        pnlActionsLayout.setHorizontalGroup(
            pnlActionsLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(pnlActionsLayout.createSequentialGroup()
                .addGap(19, 19, 19)
                .addGroup(pnlActionsLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(pnlActionsLayout.createSequentialGroup()
                        .addComponent(btnRecordDonation)
                        .addGap(18, 18, 18)
                        .addComponent(btnUpdateDonor))
                    .addGroup(pnlActionsLayout.createSequentialGroup()
                        .addComponent(jLabel5, javax.swing.GroupLayout.PREFERRED_SIZE, 140, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addGap(18, 18, 18)
                        .addComponent(lblSelectedDonor, javax.swing.GroupLayout.PREFERRED_SIZE, 140, javax.swing.GroupLayout.PREFERRED_SIZE)))
                .addGap(18, 18, 18)
                .addGroup(pnlActionsLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(pnlActionsLayout.createSequentialGroup()
                        .addComponent(jLabel6)
                        .addGap(18, 18, 18)
                        .addComponent(txtDonationDate, javax.swing.GroupLayout.PREFERRED_SIZE, 134, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addGap(29, 29, 29)
                        .addComponent(jLabel7)
                        .addGap(18, 18, 18)
                        .addComponent(txtDonationUnits, javax.swing.GroupLayout.PREFERRED_SIZE, 93, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addComponent(btnDeleteDonor))
                .addContainerGap(167, Short.MAX_VALUE))
        );
        pnlActionsLayout.setVerticalGroup(
            pnlActionsLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(pnlActionsLayout.createSequentialGroup()
                .addGap(14, 14, 14)
                .addGroup(pnlActionsLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(jLabel5, javax.swing.GroupLayout.PREFERRED_SIZE, 24, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(lblSelectedDonor)
                    .addComponent(jLabel6)
                    .addComponent(txtDonationDate, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(jLabel7)
                    .addComponent(txtDonationUnits, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED, 29, Short.MAX_VALUE)
                .addGroup(pnlActionsLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(btnRecordDonation)
                    .addComponent(btnUpdateDonor)
                    .addComponent(btnDeleteDonor))
                .addGap(24, 24, 24))
        );

        javax.swing.GroupLayout layout = new javax.swing.GroupLayout(this);
        this.setLayout(layout);
        layout.setHorizontalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(scrollResults)
                    .addComponent(pnlCriteria, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addComponent(pnlActions, javax.swing.GroupLayout.DEFAULT_SIZE, 988, Short.MAX_VALUE))
                .addContainerGap())
        );
        layout.setVerticalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addComponent(pnlCriteria, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(18, 18, 18)
                .addComponent(scrollResults, javax.swing.GroupLayout.PREFERRED_SIZE, 100, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(18, 18, 18)
                .addComponent(pnlActions, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addContainerGap(javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
        );
    }// </editor-fold>//GEN-END:initComponents

    private void chkCompatibleActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_chkCompatibleActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_chkCompatibleActionPerformed

    private void btnSearchActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnSearchActionPerformed
        // TODO add your handling code here:
        runSearch(true);
    }//GEN-LAST:event_btnSearchActionPerformed

    private void btnRecordDonationActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnRecordDonationActionPerformed
        // TODO add your handling code here:
        recordDonation();
    }//GEN-LAST:event_btnRecordDonationActionPerformed

    private void txtDonationDateActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_txtDonationDateActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_txtDonationDateActionPerformed

    private void btnDeleteDonorActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnDeleteDonorActionPerformed
        // TODO add your handling code here:
        deleteDonor();
    }//GEN-LAST:event_btnDeleteDonorActionPerformed

    private void btnUpdateDonorActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnUpdateDonorActionPerformed
        // TODO add your handling code here:
        updateDonor();
    }//GEN-LAST:event_btnUpdateDonorActionPerformed

    private void txtSearchAreaActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_txtSearchAreaActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_txtSearchAreaActionPerformed

    private void cmbSearchBloodGroupActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_cmbSearchBloodGroupActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_cmbSearchBloodGroupActionPerformed

    private void btnResetSearchActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnResetSearchActionPerformed
        // TODO add your handling code here:
        resetSearch();
    }//GEN-LAST:event_btnResetSearchActionPerformed

    private void chkEligibleOnlyActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_chkEligibleOnlyActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_chkEligibleOnlyActionPerformed

    private void txtSearchPincodeActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_txtSearchPincodeActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_txtSearchPincodeActionPerformed

    private void txtSearchCityActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_txtSearchCityActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_txtSearchCityActionPerformed

    private void txtDonationUnitsActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_txtDonationUnitsActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_txtDonationUnitsActionPerformed


    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JButton btnDeleteDonor;
    private javax.swing.JButton btnRecordDonation;
    private javax.swing.JButton btnResetSearch;
    private javax.swing.JButton btnSearch;
    private javax.swing.JButton btnUpdateDonor;
    private javax.swing.JCheckBox chkCompatible;
    private javax.swing.JCheckBox chkEligibleOnly;
    private javax.swing.JComboBox<String> cmbSearchBloodGroup;
    private javax.swing.JLabel jLabel1;
    private javax.swing.JLabel jLabel2;
    private javax.swing.JLabel jLabel3;
    private javax.swing.JLabel jLabel4;
    private javax.swing.JLabel jLabel5;
    private javax.swing.JLabel jLabel6;
    private javax.swing.JLabel jLabel7;
    private javax.swing.JLabel lblSelectedDonor;
    private javax.swing.JPanel pnlActions;
    private javax.swing.JPanel pnlCriteria;
    private javax.swing.JScrollPane scrollResults;
    private javax.swing.JTable tblSearchResults;
    private javax.swing.JTextField txtDonationDate;
    private javax.swing.JTextField txtDonationUnits;
    private javax.swing.JTextField txtSearchArea;
    private javax.swing.JTextField txtSearchCity;
    private javax.swing.JTextField txtSearchPincode;
    // End of variables declaration//GEN-END:variables
}
