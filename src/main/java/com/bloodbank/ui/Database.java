/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.bloodbank.ui;

import java.awt.Component;
import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JOptionPane;

/*
 * Everything the app needs for the database, in one file:
 *   DBConnection        - login details, connection, creates the tables
 *   Donor               - one donor row
 *   DonorDAO            - all queries (save, search, donations, stock)
 *   BloodCompatibility  - which groups can donate to which
 *   Eligibility         - 90-day rule
 *   Validator           - input checks
 *   UiUtil              - message boxes
 */

/** Holds the database settings and creates connections. */
class DBConnection {

    private static final String HOST = "localhost";
    private static final String PORT = "3306";
    private static final String DB_NAME = "bloodbank";
    private static final String USER = "root";
    private static final String PASSWORD = "gaurav@2007";   // <-- change this

    private static final String PARAMS = "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";

    private static final String SERVER_URL = "jdbc:mysql://" + HOST + ":" + PORT + "/" + PARAMS;
    private static final String DB_URL = "jdbc:mysql://" + HOST + ":" + PORT + "/" + DB_NAME + PARAMS;

    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(DB_URL, USER, PASSWORD);
    }

    /** Creates the database, the tables and the 8 blood group rows if they do not exist yet. */
    public static void initSchema() throws SQLException {
        try (Connection con = DriverManager.getConnection(SERVER_URL, USER, PASSWORD);
             Statement st = con.createStatement()) {
            st.executeUpdate("CREATE DATABASE IF NOT EXISTS " + DB_NAME + " CHARACTER SET utf8mb4");
        }

        try (Connection con = getConnection(); Statement st = con.createStatement()) {
            st.executeUpdate("CREATE TABLE IF NOT EXISTS donors ("
                    + "donor_id INT AUTO_INCREMENT PRIMARY KEY, "
                    + "name VARCHAR(80) NOT NULL, "
                    + "age INT NOT NULL, "
                    + "gender VARCHAR(10) NOT NULL, "
                    + "blood_group VARCHAR(3) NOT NULL, "
                    + "phone VARCHAR(15) NOT NULL UNIQUE, "
                    + "city VARCHAR(50) NOT NULL, "
                    + "area VARCHAR(60) NOT NULL, "
                    + "pincode VARCHAR(10) NOT NULL, "
                    + "address VARCHAR(200), "
                    + "last_donation DATE NULL)");

            st.executeUpdate("CREATE TABLE IF NOT EXISTS blood_stock ("
                    + "blood_group VARCHAR(3) PRIMARY KEY, "
                    + "units INT NOT NULL DEFAULT 0)");

            st.executeUpdate("CREATE TABLE IF NOT EXISTS donations ("
                    + "donation_id INT AUTO_INCREMENT PRIMARY KEY, "
                    + "donor_id INT NOT NULL, "
                    + "units INT NOT NULL, "
                    + "donation_date DATE NOT NULL, "
                    + "FOREIGN KEY (donor_id) REFERENCES donors(donor_id) ON DELETE CASCADE)");

            st.executeUpdate("INSERT IGNORE INTO blood_stock (blood_group, units) VALUES "
                    + "('A+',0),('A-',0),('B+',0),('B-',0),('AB+',0),('AB-',0),('O+',0),('O-',0)");
        }
    }
}

/** One donor row. totalUnits is the sum of all units this donor has donated. */
class Donor {
    public int id;
    public String name;
    public int age;
    public String gender;
    public String bloodGroup;
    public String phone;
    public String city;
    public String area;
    public String pincode;
    public String address;
    public LocalDate lastDonation;   // null if the donor has never donated
    public int totalUnits;
}

/** Which donor blood groups can give blood to a patient of a given group. */
class BloodCompatibility {

    public static final List<String> GROUPS = List.of("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-");

    private static final Map<String, List<String>> CAN_RECEIVE_FROM = Map.of(
            "A+",  List.of("A+", "A-", "O+", "O-"),
            "A-",  List.of("A-", "O-"),
            "B+",  List.of("B+", "B-", "O+", "O-"),
            "B-",  List.of("B-", "O-"),
            "AB+", List.of("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-"),
            "AB-", List.of("A-", "B-", "AB-", "O-"),
            "O+",  List.of("O+", "O-"),
            "O-",  List.of("O-")
    );

    /** Donor groups that can safely donate to a patient whose group is patientGroup. */
    public static List<String> donorsFor(String patientGroup) {
        List<String> list = CAN_RECEIVE_FROM.get(patientGroup);
        return list == null ? List.of() : list;
    }
}

/** A donor can donate again 90 days (about 3 months) after the last donation. */
class Eligibility {

    public static final int GAP_DAYS = 90;

    public static LocalDate nextEligibleDate(LocalDate lastDonation) {
        return lastDonation == null ? null : lastDonation.plusDays(GAP_DAYS);
    }

    public static boolean isEligible(LocalDate lastDonation, LocalDate onDate) {
        return lastDonation == null || !onDate.isBefore(lastDonation.plusDays(GAP_DAYS));
    }

    /** "Yes" or "Wait N days", as shown in the Eligible column. */
    public static String label(LocalDate lastDonation, LocalDate today) {
        if (isEligible(lastDonation, today)) {
            return "Yes";
        }
        long days = ChronoUnit.DAYS.between(today, nextEligibleDate(lastDonation));
        return "Wait " + days + (days == 1 ? " day" : " days");
    }
}

/** Input checks shared by the Donors page and the Update Donor dialog. */
class Validator {

    public static final int MIN_AGE = 18;
    public static final int MAX_AGE = 65;
    public static final int MAX_UNITS = 10;

    /** Returns an error message, or null if everything is fine. */
    public static String donorError(String name, String ageText, String phone,
                                    String city, String area, String pincode) {
        if (name.isEmpty()) {
            return "Please enter the donor's name.";
        }
        if (!name.matches("\\p{L}[\\p{L} .'-]{1,59}")) {
            return "Name can contain only letters and spaces.";
        }
        int age;
        try {
            age = Integer.parseInt(ageText);
        } catch (NumberFormatException ex) {
            return "Age must be a number.";
        }
        if (age < MIN_AGE || age > MAX_AGE) {
            return "Donor age must be between " + MIN_AGE + " and " + MAX_AGE + ".";
        }
        if (!phone.matches("\\d{10}")) {
            return "Phone number must be exactly 10 digits.";
        }
        if (city.isEmpty() || city.length() > 50) {
            return "Please enter the city (up to 50 characters).";
        }
        if (area.isEmpty() || area.length() > 60) {
            return "Please enter the area (up to 60 characters).";
        }
        if (!pincode.matches("\\d{6}")) {
            return "Pincode must be exactly 6 digits.";
        }
        return null;
    }

    /** Returns the number of units, or -1 if the text is not a whole number from 1 to MAX_UNITS. */
    public static int parseUnits(String text) {
        try {
            int units = Integer.parseInt(text.trim());
            return (units >= 1 && units <= MAX_UNITS) ? units : -1;
        } catch (NumberFormatException ex) {
            return -1;
        }
    }
}

/** Small helpers for message boxes. */
class UiUtil {

    public static void info(Component parent, String message) {
        JOptionPane.showMessageDialog(parent, message, "Blood Bank", JOptionPane.INFORMATION_MESSAGE);
    }

    public static void warn(Component parent, String message) {
        JOptionPane.showMessageDialog(parent, message, "Please check", JOptionPane.WARNING_MESSAGE);
    }

    public static boolean confirm(Component parent, String message) {
        return JOptionPane.showConfirmDialog(parent, message, "Please confirm",
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE) == JOptionPane.YES_OPTION;
    }

    public static void dbError(Component parent, Exception ex) {
        ex.printStackTrace();
        JOptionPane.showMessageDialog(parent,
                "Database problem:\n" + ex.getMessage()
                + "\n\nCheck that MySQL is running and that the login details in Database.java are correct.",
                "Database error", JOptionPane.ERROR_MESSAGE);
    }
}

/** All database work for donors, donations and blood stock. */
class DonorDAO {

    private static final String SELECT_DONOR =
            "SELECT d.donor_id, d.name, d.age, d.gender, d.blood_group, d.phone, d.city, d.area, "
            + "d.pincode, d.address, d.last_donation, "
            + "(SELECT COALESCE(SUM(n.units), 0) FROM donations n WHERE n.donor_id = d.donor_id) AS total_units "
            + "FROM donors d";

    // ---------------------------------------------------------------- donors

    /** Adds a new donor together with their first donation (adds the units to stock). Returns the new donor ID. */
    public int addDonor(Donor d, int units, LocalDate donationDate) throws SQLException {
        try (Connection con = DBConnection.getConnection()) {
            con.setAutoCommit(false);
            try {
                int newId;
                String sql = "INSERT INTO donors (name, age, gender, blood_group, phone, city, area, pincode, address) "
                        + "VALUES (?,?,?,?,?,?,?,?,?)";
                try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, d.name);
                    ps.setInt(2, d.age);
                    ps.setString(3, d.gender);
                    ps.setString(4, d.bloodGroup);
                    ps.setString(5, d.phone);
                    ps.setString(6, d.city);
                    ps.setString(7, d.area);
                    ps.setString(8, d.pincode);
                    ps.setString(9, d.address);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        newId = keys.getInt(1);
                    }
                }
                addDonationRows(con, newId, d.bloodGroup, units, donationDate);
                con.commit();
                return newId;
            } catch (SQLException ex) {
                con.rollback();
                throw ex;
            }
        }
    }

    public boolean phoneExists(String phone, int excludeDonorId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM donors WHERE phone = ? AND donor_id <> ?";
        try (Connection con = DBConnection.getConnection(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, phone);
            ps.setInt(2, excludeDonorId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    public List<Donor> getAllDonors() throws SQLException {
        List<Donor> list = new ArrayList<>();
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(SELECT_DONOR + " ORDER BY d.donor_id DESC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapRow(rs));
            }
        }
        return list;
    }

    public Donor getDonor(int donorId) throws SQLException {
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(SELECT_DONOR + " WHERE d.donor_id = ?")) {
            ps.setInt(1, donorId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    /** Changes the donor's details. The blood group is not changed here because the stock depends on it. */
    public void updateDonor(Donor d) throws SQLException {
        String sql = "UPDATE donors SET name=?, age=?, gender=?, phone=?, city=?, area=?, pincode=?, address=? "
                + "WHERE donor_id=?";
        try (Connection con = DBConnection.getConnection(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, d.name);
            ps.setInt(2, d.age);
            ps.setString(3, d.gender);
            ps.setString(4, d.phone);
            ps.setString(5, d.city);
            ps.setString(6, d.area);
            ps.setString(7, d.pincode);
            ps.setString(8, d.address);
            ps.setInt(9, d.id);
            ps.executeUpdate();
        }
    }

    /** Deletes the donor and their donation records. Blood already in stock stays in stock. */
    public void deleteDonor(int donorId) throws SQLException {
        try (Connection con = DBConnection.getConnection()) {
            con.setAutoCommit(false);
            try {
                try (PreparedStatement ps = con.prepareStatement("DELETE FROM donations WHERE donor_id = ?")) {
                    ps.setInt(1, donorId);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = con.prepareStatement("DELETE FROM donors WHERE donor_id = ?")) {
                    ps.setInt(1, donorId);
                    ps.executeUpdate();
                }
                con.commit();
            } catch (SQLException ex) {
                con.rollback();
                throw ex;
            }
        }
    }

    // ------------------------------------------------------------- donations

    /** Records another donation: saves it, adds the units to stock and updates the last donation date. */
    public void recordDonation(int donorId, int units, LocalDate donationDate) throws SQLException {
        try (Connection con = DBConnection.getConnection()) {
            con.setAutoCommit(false);
            try {
                String group;
                try (PreparedStatement ps = con.prepareStatement("SELECT blood_group FROM donors WHERE donor_id = ?")) {
                    ps.setInt(1, donorId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new SQLException("This donor no longer exists.");
                        }
                        group = rs.getString(1);
                    }
                }
                addDonationRows(con, donorId, group, units, donationDate);
                con.commit();
            } catch (SQLException ex) {
                con.rollback();
                throw ex;
            }
        }
    }

    /** Shared by addDonor and recordDonation. Runs inside the caller's transaction. */
    private void addDonationRows(Connection con, int donorId, String bloodGroup, int units, LocalDate date)
            throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO donations (donor_id, units, donation_date) VALUES (?,?,?)")) {
            ps.setInt(1, donorId);
            ps.setInt(2, units);
            ps.setDate(3, Date.valueOf(date));
            ps.executeUpdate();
        }
        try (PreparedStatement ps = con.prepareStatement(
                "UPDATE blood_stock SET units = units + ? WHERE blood_group = ?")) {
            ps.setInt(1, units);
            ps.setString(2, bloodGroup);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = con.prepareStatement(
                "UPDATE donors SET last_donation = ? WHERE donor_id = ? "
                + "AND (last_donation IS NULL OR last_donation < ?)")) {
            ps.setDate(1, Date.valueOf(date));
            ps.setInt(2, donorId);
            ps.setDate(3, Date.valueOf(date));
            ps.executeUpdate();
        }
    }

    // ---------------------------------------------------------------- search

    /**
     * Finds donors. Any argument that is null or empty is ignored.
     * City must match exactly (ignoring case), area matches part of the text, pincode must match exactly.
     */
    public List<Donor> search(List<String> bloodGroups, String city, String area, String pincode)
            throws SQLException {
        StringBuilder sql = new StringBuilder(SELECT_DONOR).append(" WHERE 1 = 1");
        List<String> params = new ArrayList<>();

        if (bloodGroups != null && !bloodGroups.isEmpty()) {
            sql.append(" AND d.blood_group IN (");
            for (int i = 0; i < bloodGroups.size(); i++) {
                sql.append(i == 0 ? "?" : ",?");
                params.add(bloodGroups.get(i));
            }
            sql.append(")");
        }
        if (city != null && !city.isEmpty()) {
            sql.append(" AND LOWER(d.city) = ?");
            params.add(city.toLowerCase());
        }
        if (area != null && !area.isEmpty()) {
            sql.append(" AND LOWER(d.area) LIKE ?");
            params.add("%" + area.toLowerCase() + "%");
        }
        if (pincode != null && !pincode.isEmpty()) {
            sql.append(" AND d.pincode = ?");
            params.add(pincode);
        }
        sql.append(" ORDER BY d.name");

        List<Donor> list = new ArrayList<>();
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setString(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    // ------------------------------------------------------- stock and counts

    /** Units in stock for each of the 8 blood groups. */
    public Map<String, Integer> getStock() throws SQLException {
        Map<String, Integer> stock = new LinkedHashMap<>();
        for (String g : BloodCompatibility.GROUPS) {
            stock.put(g, 0);
        }
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT blood_group, units FROM blood_stock");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                stock.put(rs.getString(1), rs.getInt(2));
            }
        }
        return stock;
    }

    public int countDonors() throws SQLException {
        return queryInt("SELECT COUNT(*) FROM donors", null);
    }

    public int countDonationsOn(LocalDate day) throws SQLException {
        return queryInt("SELECT COUNT(*) FROM donations WHERE donation_date = ?", Date.valueOf(day));
    }

    public int totalUnitsInStock() throws SQLException {
        return queryInt("SELECT COALESCE(SUM(units), 0) FROM blood_stock", null);
    }

    // --------------------------------------------------------------- helpers

    private int queryInt(String sql, Date param) throws SQLException {
        try (Connection con = DBConnection.getConnection(); PreparedStatement ps = con.prepareStatement(sql)) {
            if (param != null) {
                ps.setDate(1, param);
            }
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private Donor mapRow(ResultSet rs) throws SQLException {
        Donor d = new Donor();
        d.id = rs.getInt("donor_id");
        d.name = rs.getString("name");
        d.age = rs.getInt("age");
        d.gender = rs.getString("gender");
        d.bloodGroup = rs.getString("blood_group");
        d.phone = rs.getString("phone");
        d.city = rs.getString("city");
        d.area = rs.getString("area");
        d.pincode = rs.getString("pincode");
        d.address = rs.getString("address");
        Date last = rs.getDate("last_donation");
        d.lastDonation = (last == null) ? null : last.toLocalDate();
        d.totalUnits = rs.getInt("total_units");
        return d;
    }
}