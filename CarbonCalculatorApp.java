import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.*;
import java.util.*;
import java.util.List;

public class CarbonCalculatorApp {

    private static final Color PAGE_BACKGROUND = new Color(239, 247, 243);
    private static final Color CARD_BACKGROUND = Color.WHITE;
    private static final Color PRIMARY = new Color(32, 113, 83);
    private static final Color SECONDARY = new Color(48, 113, 151);
    private static final Color TEXT = new Color(35, 54, 48);
    private static final Color MUTED_TEXT = new Color(102, 122, 114);
    private static final Color FIELD_BORDER = new Color(214, 226, 220);
    private static final String[] LIFESTYLE_CATEGORIES = {
            "Custom values", "Student", "Homemaker", "Working Professional", "Business Traveler",
            "Freelancer / Remote Worker", "Industrial Worker", "Government Representative",
            "Retired / Senior", "Medical Professional", "Tech Employee",
            "Airline Staff", "Environmental Activist"
    };
    private static final double[][] LIFESTYLE_PRESETS = {
            {10, 120, 4, 1}, {30, 250, 7, 1}, {80, 350, 7, 5},
            {150, 400, 10, 25}, {20, 300, 6, 2}, {100, 450, 10, 3},
            {200, 500, 10, 40}, {15, 200, 5, 0}, {60, 300, 8, 2},
            {70, 350, 6, 5}, {30, 250, 8, 100}, {5, 150, 0, 0}
    };

    private JFrame frame;
    private JPanel loginPanel;
    private JPanel inputPanel;
    private JLabel loginStatusLabel;
    private String currentUser = null;

    // 🔹 Database connection details
    private static final String DB_URL = "jdbc:mysql://localhost:3306/ecometer?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true";
    private static final String DB_USER = "root";
    private static final String DB_PASSWORD = "";

    public CarbonCalculatorApp() {
        frame = new JFrame("Ecometer");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int width = Math.min(1040, Math.max(720, screen.width - 32));
        int height = Math.min(820, Math.max(600, screen.height - 32));
        frame.setSize(width, height);
        frame.setMinimumSize(new Dimension(Math.min(800, width), Math.min(600, height)));
        frame.setLocation(screen.x + (screen.width - width) / 2,
                screen.y + (screen.height - height) / 2);

        initLoginPanel();
        initInputPanel();

        frame.add(loginPanel);
        frame.setVisible(true);
    }

    // Save emission data
    private boolean saveEmission(String username, String month, int year,
                                 double carKm, double electricityKwh, double meatMeals, double flights, double totalEmission) {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASSWORD)) {
                String schema = conn.getCatalog();
                String table = "user_emissions";

                // Check if table exists
                try (PreparedStatement psExist = conn.prepareStatement(
                        "SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?")) {
                    psExist.setString(1, schema);
                    psExist.setString(2, table);
                    try (ResultSet rs = psExist.executeQuery()) {
                        if (!rs.next()) {
                            JOptionPane.showMessageDialog(frame, "The table 'user_emissions' does not exist in the database. Please create it first.");
                            return false;
                        }
                    }
                }

                // Get columns
                Set<String> cols = new HashSet<>();
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?")) {
                    ps.setString(1, schema);
                    ps.setString(2, table);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) cols.add(rs.getString(1).toLowerCase());
                    }
                }

                boolean hasUserId = cols.contains("user_id");
                String usernameCol = null;
                for (String cand : new String[]{"user_name", "username", "user"}) if (cols.contains(cand)) { usernameCol = cand; break; }

                Integer resolvedUserId = null;
                if (hasUserId) {
                    try (PreparedStatement psUid = conn.prepareStatement("SELECT id FROM user_data WHERE user_name = ? LIMIT 1")) {
                        psUid.setString(1, username);
                        try (ResultSet rs = psUid.executeQuery()) {
                            if (rs.next()) resolvedUserId = rs.getInt(1);
                        }
                    }
                    if (resolvedUserId == null) {
                        JOptionPane.showMessageDialog(frame, "User not found in 'user_data' table.");
                        return false;
                    }
                }

                // Determine month parameter type
                Integer monthInt = null;
                try { monthInt = Integer.parseInt(month); } catch (NumberFormatException ignore) { }

                // Check for existing row for this user/month/year
                String existQuery;
                if (hasUserId) {
                    existQuery = "SELECT id FROM user_emissions WHERE year = ? AND month = ? AND user_id = ? LIMIT 1";
                } else if (usernameCol != null) {
                    existQuery = "SELECT id FROM user_emissions WHERE year = ? AND month = ? AND " + usernameCol + " = ? LIMIT 1";
                } else {
                    JOptionPane.showMessageDialog(frame, "Could not determine user column in 'user_emissions'.");
                    return false;
                }

                Integer existingId = null;
                try (PreparedStatement psEx = conn.prepareStatement(existQuery)) {
                    psEx.setInt(1, year);
                    if (monthInt != null) psEx.setInt(2, monthInt); else psEx.setString(2, month);
                    if (hasUserId) psEx.setInt(3, resolvedUserId); else psEx.setString(3, username);
                    try (ResultSet rs = psEx.executeQuery()) {
                        if (rs.next()) existingId = rs.getInt(1);
                    }
                }

                if (existingId != null) {
                    int choice = JOptionPane.showConfirmDialog(frame, "You already entered values for that month/year. Do you want to update them?", "Update existing data", JOptionPane.YES_NO_OPTION);
                    if (choice != JOptionPane.YES_OPTION) {
                        return false; // user chose not to update
                    }

                    // perform update
                    String upd = "UPDATE user_emissions SET car_km = ?, electricity_kwh = ?, meat_meals = ?, flights = ?, total_emission = ? WHERE id = ?";
                    try (PreparedStatement psUp = conn.prepareStatement(upd)) {
                        psUp.setDouble(1, carKm);
                        psUp.setDouble(2, electricityKwh);
                        psUp.setDouble(3, meatMeals);
                        psUp.setDouble(4, flights);
                        psUp.setDouble(5, totalEmission);
                        psUp.setInt(6, existingId);
                        psUp.executeUpdate();
                        return true;
                    }
                }

                // No existing row -> insert
                String insert = "INSERT INTO user_emissions (" + (hasUserId ? "user_id" : usernameCol) + ", car_km, electricity_kwh, meat_meals, flights, total_emission, month, year) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
                try (PreparedStatement stmt = conn.prepareStatement(insert)) {
                    if (hasUserId) stmt.setInt(1, resolvedUserId); else stmt.setString(1, username);
                    stmt.setDouble(2, carKm);
                    stmt.setDouble(3, electricityKwh);
                    stmt.setDouble(4, meatMeals);
                    stmt.setDouble(5, flights);
                    stmt.setDouble(6, totalEmission);
                    if (monthInt != null) stmt.setInt(7, monthInt); else stmt.setString(7, month);
                    stmt.setInt(8, year);
                    stmt.executeUpdate();
                    return true;
                }
            }
        } catch (Exception ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(frame, "Failed to save emission data: " + ex.getMessage());
            return false;
        }
    }

    private void initLoginPanel() {
        loginPanel = new JPanel(new GridBagLayout());
        loginPanel.setBackground(PAGE_BACKGROUND);
        loginPanel.setBorder(new EmptyBorder(32, 24, 32, 24));

        JPanel card = createCard();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(226, 235, 230), 1, true),
                new EmptyBorder(26, 40, 26, 40)));
        card.setPreferredSize(new Dimension(520, 610));

        JPanel brandRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        brandRow.setOpaque(false);
        JLabel brandMark = new JLabel("E", SwingConstants.CENTER) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g2 = (Graphics2D) graphics.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(PRIMARY);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                g2.dispose();
                super.paintComponent(graphics);
            }
        };
        brandMark.setFont(new Font("SansSerif", Font.BOLD, 18));
        brandMark.setForeground(Color.WHITE);
        brandMark.setPreferredSize(new Dimension(38, 38));
        brandRow.add(brandMark);
        JLabel brand = new JLabel("Ecometer");
        brand.setFont(new Font("SansSerif", Font.BOLD, 20));
        brand.setForeground(TEXT);
        brandRow.add(brand);
        brandRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        brandRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel eyebrow = createSectionEyebrow("CARBON FOOTPRINT CALCULATOR");
        eyebrow.setFont(new Font("SansSerif", Font.BOLD, 13));
        JLabel title = new JLabel("Welcome back");
        title.setFont(new Font("SansSerif", Font.BOLD, 38));
        title.setForeground(TEXT);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel subtitle = new JLabel("<html>Sign in to estimate emissions and review your saved<br>history.</html>");
        subtitle.setFont(new Font("SansSerif", Font.PLAIN, 16));
        subtitle.setForeground(MUTED_TEXT);
        subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField userField = new JTextField();
        JPasswordField passField = new JPasswordField();
        styleTextField(userField);
        stylePasswordField(passField);
        userField.setPreferredSize(new Dimension(420, 54));
        userField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 54));

        JLabel userLabel = createFieldLabel("Username");
        JLabel passLabel = createFieldLabel("Password");

        loginStatusLabel = new JLabel("Account created. You can sign in now.");
        loginStatusLabel.setFont(new Font("SansSerif", Font.PLAIN, 14));
        loginStatusLabel.setForeground(PRIMARY);
        loginStatusLabel.setOpaque(true);
        loginStatusLabel.setBackground(new Color(237, 248, 241));
        loginStatusLabel.setBorder(new EmptyBorder(15, 16, 15, 16));
        loginStatusLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        loginStatusLabel.setVisible(false);

        JButton loginButton = createButton("Sign in", PRIMARY);
        loginButton.setFont(new Font("SansSerif", Font.BOLD, 17));
        loginButton.setAlignmentX(Component.LEFT_ALIGNMENT);
        loginButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
        JButton registerButton = new JButton("Create an account");
        registerButton.setFont(new Font("SansSerif", Font.BOLD, 14));
        registerButton.setForeground(PRIMARY);
        registerButton.setContentAreaFilled(false);
        registerButton.setBorderPainted(false);
        registerButton.setFocusPainted(false);
        registerButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JPanel passwordHeader = new JPanel(new BorderLayout());
        passwordHeader.setOpaque(false);
        passwordHeader.setAlignmentX(Component.LEFT_ALIGNMENT);
        passwordHeader.add(passLabel, BorderLayout.WEST);

        JPanel accountPrompt = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
        accountPrompt.setOpaque(false);
        JLabel newHere = new JLabel("New here?");
        newHere.setFont(new Font("SansSerif", Font.PLAIN, 14));
        newHere.setForeground(MUTED_TEXT);
        accountPrompt.add(newHere);
        accountPrompt.add(registerButton);
        accountPrompt.setAlignmentX(Component.CENTER_ALIGNMENT);

        card.add(brandRow);
        card.add(Box.createVerticalStrut(28));
        card.add(eyebrow);
        card.add(Box.createVerticalStrut(12));
        card.add(title);
        card.add(Box.createVerticalStrut(10));
        card.add(subtitle);
        card.add(Box.createVerticalStrut(20));
        card.add(loginStatusLabel);
        card.add(Box.createVerticalStrut(16));
        userLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(userLabel);
        card.add(Box.createVerticalStrut(7));
        userField.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(userField);
        card.add(Box.createVerticalStrut(14));
        card.add(passwordHeader);
        card.add(Box.createVerticalStrut(7));
        JPanel passwordEntry = createPasswordEntry(passField);
        passwordEntry.setAlignmentX(Component.LEFT_ALIGNMENT);
        passwordEntry.setMaximumSize(new Dimension(Integer.MAX_VALUE, 54));
        card.add(passwordEntry);
        card.add(Box.createVerticalStrut(22));
        card.add(loginButton);
        card.add(Box.createVerticalStrut(20));
        card.add(accountPrompt);

        GridBagConstraints cardConstraints = new GridBagConstraints();
        cardConstraints.fill = GridBagConstraints.VERTICAL;
        cardConstraints.weighty = 1;
        loginPanel.add(createCardScrollPane(card), cardConstraints);

        loginButton.addActionListener(e -> {
            String username = userField.getText().trim();
            String password = new String(passField.getPassword()).trim();

            if (username.isEmpty() || password.isEmpty()) {
                JOptionPane.showMessageDialog(frame, "Please enter both username and password.");
                return;
            }

            if (checkLogin(username, password)) {
                currentUser = username;
                frame.getContentPane().removeAll();
                frame.add(inputPanel);
                frame.revalidate();
                frame.repaint();
            } else {
                JOptionPane.showMessageDialog(frame, "Invalid username or password.");
            }
        });

        registerButton.addActionListener(e -> showCreateAccountDialog());
    }

    private boolean checkLogin(String username, String password) {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASSWORD)) {
                String query = "SELECT 1 FROM user_data WHERE user_name = ? AND password = ? LIMIT 1";
                try (PreparedStatement stmt = conn.prepareStatement(query)) {
                    stmt.setString(1, username);
                    stmt.setString(2, password);
                    ResultSet rs = stmt.executeQuery();
                    return rs.next();
                }
            }
        } catch (Exception ex) {
            ex.printStackTrace();
            return false;
        }
    }
                                 
    private void showCreateAccountDialog() {
        JTextField newUser = new JTextField(12);
        JPasswordField newPass = new JPasswordField(12);
        styleTextField(newUser);
        stylePasswordField(newPass);

        JPanel p = new JPanel(new GridBagLayout());
        p.setBackground(CARD_BACKGROUND);
        p.setBorder(new EmptyBorder(12, 12, 12, 12));
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.insets = new Insets(6, 6, 6, 6);
        constraints.anchor = GridBagConstraints.WEST;
        constraints.gridx = 0;
        constraints.gridy = 0;
        p.add(createFieldLabel("Username"), constraints);
        constraints.gridx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.weightx = 1;
        p.add(newUser, constraints);
        constraints.gridx = 0;
        constraints.gridy = 1;
        constraints.fill = GridBagConstraints.NONE;
        constraints.weightx = 0;
        p.add(createFieldLabel("Password"), constraints);
        constraints.gridx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.weightx = 1;
        p.add(createPasswordEntry(newPass), constraints);

        int result = JOptionPane.showConfirmDialog(frame, p, "Create Account", JOptionPane.OK_CANCEL_OPTION);
        if (result == JOptionPane.OK_OPTION
                && createUser(newUser.getText().trim(), new String(newPass.getPassword()).trim())) {
            loginStatusLabel.setVisible(true);
            loginPanel.revalidate();
            loginPanel.repaint();
        }
    }

    private boolean createUser(String username, String password) {
        if (username.isEmpty() || password.isEmpty()) {
            JOptionPane.showMessageDialog(frame, "Username and password cannot be empty.");
            return false;
        }
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASSWORD)) {
                String insert = "INSERT INTO user_data (user_name, password) VALUES (?, ?)";
                try (PreparedStatement stmt = conn.prepareStatement(insert)) {
                    stmt.setString(1, username);
                    stmt.setString(2, password);
                    stmt.executeUpdate();
                    return true;
                }
            }
        } catch (SQLIntegrityConstraintViolationException e) {
            JOptionPane.showMessageDialog(frame, "Username already exists.");
            return false;
        } catch (Exception e) {
            e.printStackTrace();
            JOptionPane.showMessageDialog(frame, "Error: " + e.getMessage());
            return false;
        }
    }

    private void initInputPanel() {
        inputPanel = new JPanel(new BorderLayout(0, 24));
        inputPanel.setBorder(new EmptyBorder(28, 34, 28, 34));
        inputPanel.setBackground(PAGE_BACKGROUND);

        JPanel header = new JPanel(new BorderLayout(20, 0));
        header.setOpaque(false);

        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        JLabel eyebrow = new JLabel("A CLEARER PICTURE, ONE MONTH AT A TIME");
        eyebrow.setFont(new Font("SansSerif", Font.BOLD, 12));
        eyebrow.setForeground(PRIMARY);
        JLabel title = new JLabel("Your monthly footprint");
        title.setFont(new Font("SansSerif", Font.BOLD, 32));
        title.setForeground(TEXT);
        JLabel subtitle = new JLabel("Small changes add up. See how your habits affect the planet.");
        subtitle.setFont(new Font("SansSerif", Font.PLAIN, 15));
        subtitle.setForeground(MUTED_TEXT);
        heading.add(eyebrow);
        heading.add(Box.createVerticalStrut(8));
        heading.add(title);
        heading.add(Box.createVerticalStrut(7));
        heading.add(subtitle);
        header.add(heading, BorderLayout.CENTER);

        JLabel logo = new JLabel(
                "<html><div style='text-align:center'><b>CO</b><br><span style='font-size:11px'>2</span></div></html>",
                SwingConstants.CENTER) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g2 = (Graphics2D) graphics.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(getBackground());
                g2.fillOval(1, 1, getWidth() - 3, getHeight() - 3);
                g2.setColor(new Color(210, 232, 218));
                g2.drawOval(1, 1, getWidth() - 3, getHeight() - 3);
                g2.dispose();
                super.paintComponent(graphics);
            }
        };
        logo.setFont(new Font("SansSerif", Font.BOLD, 18));
        logo.setForeground(PRIMARY);
        logo.setOpaque(false);
        logo.setBackground(new Color(232, 246, 238));
        logo.setBorder(new EmptyBorder(12, 16, 12, 16));
        logo.setPreferredSize(new Dimension(78, 78));
        header.add(logo, BorderLayout.EAST);
        inputPanel.add(header, BorderLayout.NORTH);

        JTextField carField = new JTextField();
        JTextField electricityField = new JTextField();
        JTextField meatField = new JTextField();
        JTextField flightsField = new JTextField();
        JComboBox<String> lifestyleCombo = new JComboBox<>(LIFESTYLE_CATEGORIES);
        String[] months = {"January", "February", "March", "April", "May", "June", "July",
                "August", "September", "October", "November", "December"};
        JComboBox<String> monthCombo = new JComboBox<>(months);
        JComboBox<String> yearCombo = new JComboBox<>(availableYears());
        yearCombo.setSelectedItem(String.valueOf(java.time.Year.now().getValue()));
        styleTextField(carField);
        styleTextField(electricityField);
        styleTextField(meatField);
        styleTextField(flightsField);
        for (JTextField field : new JTextField[]{carField, electricityField, meatField, flightsField}) {
            field.setPreferredSize(new Dimension(220, 40));
            field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        }
        lifestyleCombo.setFont(new Font("SansSerif", Font.PLAIN, 14));
        lifestyleCombo.setForeground(TEXT);
        lifestyleCombo.setBackground(Color.WHITE);
        lifestyleCombo.setBorder(BorderFactory.createLineBorder(FIELD_BORDER, 1, true));
        lifestyleCombo.setPreferredSize(new Dimension(300, 40));
        lifestyleCombo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        monthCombo.setFont(new Font("SansSerif", Font.PLAIN, 14));
        monthCombo.setForeground(TEXT);
        monthCombo.setBackground(Color.WHITE);
        monthCombo.setBorder(BorderFactory.createLineBorder(FIELD_BORDER, 1, true));
        monthCombo.setPreferredSize(new Dimension(180, 40));
        yearCombo.setFont(new Font("SansSerif", Font.PLAIN, 14));
        yearCombo.setForeground(TEXT);
        yearCombo.setBackground(Color.WHITE);
        yearCombo.setBorder(BorderFactory.createLineBorder(FIELD_BORDER, 1, true));
        yearCombo.setPreferredSize(new Dimension(150, 40));

        JLabel categoryHint = new JLabel("Custom values selected. Enter or edit each estimate.");
        categoryHint.setFont(new Font("SansSerif", Font.PLAIN, 12));
        categoryHint.setForeground(MUTED_TEXT);
        JLabel estimateDateLabel = new JLabel();
        estimateDateLabel.setFont(new Font("SansSerif", Font.BOLD, 17));
        estimateDateLabel.setForeground(TEXT);
        monthCombo.setSelectedIndex(java.time.LocalDate.now().getMonthValue() - 1);
        updateReportPeriod(estimateDateLabel, monthCombo, yearCombo);

        monthCombo.addActionListener(e -> updateReportPeriod(estimateDateLabel, monthCombo, yearCombo));
        yearCombo.addActionListener(e -> updateReportPeriod(estimateDateLabel, monthCombo, yearCombo));

        JPanel activityCard = createCard();
        activityCard.setLayout(new BoxLayout(activityCard, BoxLayout.Y_AXIS));
        activityCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(226, 235, 230), 1, true),
                new EmptyBorder(22, 24, 22, 24)));
        activityCard.add(createSectionEyebrow("YOUR ACTIVITY"));
        activityCard.add(Box.createVerticalStrut(7));
        activityCard.add(createCardTitle("Monthly inputs"));
        activityCard.add(Box.createVerticalStrut(18));
        addInputRow(activityCard, "Optional lifestyle starting point", lifestyleCombo);
        categoryHint.setAlignmentX(Component.LEFT_ALIGNMENT);
        activityCard.add(categoryHint);
        activityCard.add(Box.createVerticalStrut(12));
        addInputRow(activityCard, "Car travel (km this month)", carField);
        addInputRow(activityCard, "Electricity (kWh this month)", electricityField);
        addInputRow(activityCard, "Meat-based meals (this month)", meatField);
        addInputRow(activityCard, "Flights (this year)", flightsField);

        JPanel datePanel = new JPanel(new GridLayout(1, 2, 12, 0));
        datePanel.setOpaque(false);
        datePanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        datePanel.add(createLabeledControl("Report month", monthCombo));
        datePanel.add(createLabeledControl("Year", yearCombo));
        activityCard.add(datePanel);
        activityCard.add(Box.createVerticalStrut(14));

        JButton calcButton = createButton("Calculate and save", PRIMARY);
        calcButton.setAlignmentX(Component.LEFT_ALIGNMENT);
        calcButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        activityCard.add(calcButton);
        activityCard.add(Box.createVerticalStrut(8));

        JButton avgButton = createButton("Yearly average", SECONDARY);
        JButton historyButton = createButton("View history", new Color(92, 103, 113));
        JPanel secondaryActions = new JPanel(new GridLayout(1, 2, 10, 0));
        secondaryActions.setOpaque(false);
        secondaryActions.setAlignmentX(Component.LEFT_ALIGNMENT);
        secondaryActions.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        secondaryActions.add(avgButton);
        secondaryActions.add(historyButton);
        activityCard.add(secondaryActions);

        JLabel estimateTotalLabel = new JLabel("--");
        estimateTotalLabel.setFont(new Font("SansSerif", Font.BOLD, 48));
        estimateTotalLabel.setForeground(TEXT);
        JLabel estimateLevelLabel = new JLabel("READY TO CALCULATE");
        estimateLevelLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        estimateLevelLabel.setForeground(PRIMARY);
        estimateLevelLabel.setOpaque(true);
        estimateLevelLabel.setBackground(new Color(226, 244, 234));
        estimateLevelLabel.setBorder(new EmptyBorder(7, 11, 7, 11));

        JLabel carBreakdown = createBreakdownValue();
        JLabel electricityBreakdown = createBreakdownValue();
        JLabel meatBreakdown = createBreakdownValue();
        JLabel flightsBreakdown = createBreakdownValue();
        JLabel adviceLabel = new JLabel("<html>Calculate an estimate to see tailored ways to lower your footprint.</html>");
        adviceLabel.setFont(new Font("SansSerif", Font.PLAIN, 13));
        adviceLabel.setForeground(TEXT);
        adviceLabel.setVerticalAlignment(SwingConstants.TOP);
        adviceLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel savedStatusLabel = new JLabel("Your estimate will be saved to your history.");
        savedStatusLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));
        savedStatusLabel.setForeground(PRIMARY);
        savedStatusLabel.setOpaque(true);
        savedStatusLabel.setBackground(new Color(237, 248, 241));
        savedStatusLabel.setBorder(new EmptyBorder(12, 13, 12, 13));
        savedStatusLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel resultCard = createCard();
        resultCard.setLayout(new BoxLayout(resultCard, BoxLayout.Y_AXIS));
        resultCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(226, 235, 230), 1, true),
                new EmptyBorder(22, 24, 22, 24)));
        resultCard.add(createSectionEyebrow("SAVED ESTIMATE"));
        resultCard.add(Box.createVerticalStrut(8));
        estimateDateLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        resultCard.add(estimateDateLabel);
        resultCard.add(Box.createVerticalStrut(18));
        estimateTotalLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        resultCard.add(estimateTotalLabel);
        JLabel unitLabel = new JLabel("kg CO₂ / month");
        unitLabel.setFont(new Font("SansSerif", Font.PLAIN, 14));
        unitLabel.setForeground(MUTED_TEXT);
        unitLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        resultCard.add(unitLabel);
        resultCard.add(Box.createVerticalStrut(12));
        estimateLevelLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        resultCard.add(estimateLevelLabel);
        resultCard.add(Box.createVerticalStrut(20));
        resultCard.add(createDivider());
        resultCard.add(createBreakdownRow("Car travel", carBreakdown));
        resultCard.add(createDivider());
        resultCard.add(createBreakdownRow("Electricity", electricityBreakdown));
        resultCard.add(createDivider());
        resultCard.add(createBreakdownRow("Meat-based food", meatBreakdown));
        resultCard.add(createDivider());
        resultCard.add(createBreakdownRow("Flights", flightsBreakdown));
        resultCard.add(createDivider());
        resultCard.add(Box.createVerticalStrut(14));
        resultCard.add(createSectionEyebrow("PERSONALIZED FEEDBACK"));
        resultCard.add(Box.createVerticalStrut(8));
        resultCard.add(adviceLabel);
        resultCard.add(Box.createVerticalStrut(14));
        resultCard.add(savedStatusLabel);

        JPanel cards = new JPanel(new GridBagLayout());
        cards.setOpaque(false);
        GridBagConstraints cardConstraints = new GridBagConstraints();
        cardConstraints.gridy = 0;
        cardConstraints.fill = GridBagConstraints.BOTH;
        cardConstraints.weighty = 1;
        cardConstraints.insets = new Insets(0, 0, 0, 18);
        cardConstraints.gridx = 0;
        cardConstraints.weightx = 0.54;
        cards.add(createCardScrollPane(activityCard), cardConstraints);
        cardConstraints.gridx = 1;
        cardConstraints.weightx = 0.46;
        cardConstraints.insets = new Insets(0, 0, 0, 0);
        cards.add(createCardScrollPane(resultCard), cardConstraints);
        inputPanel.add(cards, BorderLayout.CENTER);

        calcButton.addActionListener(e -> {
            try {
                double car = Double.parseDouble(carField.getText());
                double elec = Double.parseDouble(electricityField.getText());
                double meat = Double.parseDouble(meatField.getText());
                double flights = Double.parseDouble(flightsField.getText());

                String yearStr = (String) yearCombo.getSelectedItem();
                if (yearStr == null) {
                    JOptionPane.showMessageDialog(frame, "Please select a report year.");
                    return;
                }
                int year;
                try {
                    year = Integer.parseInt(yearStr);
                } catch (NumberFormatException nfe) {
                    JOptionPane.showMessageDialog(frame, "Please enter a valid numeric year (e.g., 2025).");
                    return;
                }
                int currentYear = java.time.Year.now().getValue();
                if (year < 1900 || year > currentYear + 1) {
                    JOptionPane.showMessageDialog(frame, "Please enter a realistic year between 1900 and " + (currentYear + 1) + ".");
                    return;
                }

                double carEmission = car * 0.21;
                double electricityEmission = elec * 0.5;
                double meatEmission = meat * 5 / 4.33;
                double flightEmission = flights * 250 / 12.0;
                double totalEmission = carEmission + electricityEmission + meatEmission + flightEmission;
                estimateTotalLabel.setText(String.format(Locale.ROOT, "%.2f", totalEmission));
                carBreakdown.setText(String.format(Locale.ROOT, "%.2f kg", carEmission));
                electricityBreakdown.setText(String.format(Locale.ROOT, "%.2f kg", electricityEmission));
                meatBreakdown.setText(String.format(Locale.ROOT, "%.2f kg", meatEmission));
                flightsBreakdown.setText(String.format(Locale.ROOT, "%.2f kg", flightEmission));
                updateEstimateLevel(estimateLevelLabel, totalEmission);
                updateReportPeriod(estimateDateLabel, monthCombo, yearCombo);

                String advice;
                Color adviceColor;

                if (totalEmission < 250) {
                    advice = "<html>🌱 Excellent! Your monthly footprint is very low.<br>" +
                            "🌟 You're leading by example. Keep up your amazing eco-conscious lifestyle!<br>" +
                            "💡 Tip: Share your sustainability practices with friends and family to inspire change.</html>";
                    adviceColor = new Color(0, 128, 0);
                } else if (totalEmission < 400) {
                    advice = "<html>👍 Good job! Your monthly footprint is low.<br>" +
                            "✅ You're doing better than most people!<br>" +
                            "💪 Keep making mindful choices, and consider exploring even greener options.</html>";
                    adviceColor = new Color(255, 165, 0);
                } else if (totalEmission < 600) {
                    advice = "<html>⚖ Balanced. You’re doing okay, but small improvements can help.<br>" +
                            "🌿 You're on the right track. Try small tweaks like energy-saving bulbs or reducing short car trips.</html>";
                    adviceColor = new Color(255, 140, 0);
                } else if (totalEmission < 800) {
                    advice = "<html>⚠ High footprint. Consider making the following changes:<br>" +
                            "- Reduce unnecessary car trips or carpool<br>" +
                            "- Unplug electronics when not in use<br>" +
                            "- Use energy-efficient appliances<br>" +
                            "- Try reducing red meat consumption<br>" +
                            "- Combine errands into one trip to save fuel</html>";
                    adviceColor = new Color(220, 20, 60);
                } else if (totalEmission < 1000) {
                    advice = "<html>🚨 Very high footprint! Significant changes are needed:<br>" +
                            "- Consider switching to an electric vehicle or using public transport<br>" +
                            "- Install solar panels or choose renewable electricity providers<br>" +
                            "- Reduce meat consumption, especially red meat<br>" +
                            "- Avoid short flights and use trains or buses when possible<br>" +
                            "- Audit your home for energy leaks and insulate properly</html>";
                    adviceColor = new Color(178, 34, 34);
                } else {
                    advice = "<html>🔥 Extreme footprint! Urgent action needed!<br>" +
                            "🌍 You may be among the top carbon emitters globally.<br>" +
                            "Suggestions:<br>" +
                            "- Stop or severely reduce flying (use virtual meetings or trains)<br>" +
                            "- Transition to a fully plant-based diet<br>" +
                            "- Sell or replace fuel-inefficient vehicles<br>" +
                            "- Conduct a full home energy audit and retrofit<br>" +
                            "- Offset your emissions by supporting reforestation or clean energy projects<br>" +
                            "- Consider lifestyle downsizing if feasible</html>";
                    adviceColor = new Color(139, 0, 0);
                }

                adviceLabel.setText(advice.replace("<html>", "<html><div style='width:330px'>")
                        .replace("</html>", "</div></html>"));
                adviceLabel.setForeground(adviceColor);

                int month = monthCombo.getSelectedIndex() + 1;
                boolean saved = saveEmission(currentUser, String.valueOf(month), year, car, elec,
                        meat / 4.33, flights / 12.0, totalEmission);
                savedStatusLabel.setText(saved
                        ? "Saved. Recalculating this month updates its record."
                        : "Estimate calculated; it was not saved.");

            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(frame, "Please enter valid data.");
            }
        });

        lifestyleCombo.addActionListener(e -> {
            int selected = lifestyleCombo.getSelectedIndex();
            if (selected > 0) {
                double[] preset = LIFESTYLE_PRESETS[selected - 1];
                carField.setText(String.format(Locale.ROOT, "%.1f", preset[0] * 4.33));
                electricityField.setText(String.format(Locale.ROOT, "%.0f", preset[1]));
                meatField.setText(String.format(Locale.ROOT, "%.1f", preset[2] * 4.33));
                flightsField.setText(String.format(Locale.ROOT, "%.0f", preset[3]));
                categoryHint.setText("Suggested values loaded. Edit any field to match your habits.");
            } else {
                categoryHint.setText("Custom values selected. Enter or edit each estimate.");
            }
        });
        avgButton.addActionListener(e -> showAverageWindow());
        historyButton.addActionListener(e -> showHistoryWindow());
    }

    private String[] availableYears() {
        int currentYear = java.time.Year.now().getValue();
        String[] years = new String[currentYear - 1898];
        for (int index = 0, year = currentYear + 1; year >= 1900; year--, index++) {
            years[index] = String.valueOf(year);
        }
        return years;
    }

    private void updateReportPeriod(JLabel label, JComboBox<String> monthCombo, JComboBox<String> yearCombo) {
        String year = (String) yearCombo.getSelectedItem();
        if (year != null && monthCombo.getSelectedIndex() >= 0) {
            label.setText(String.format(Locale.ROOT, "%s-%02d", year, monthCombo.getSelectedIndex() + 1));
        } else {
            label.setText("Select report period");
        }
    }

    private void updateEstimateLevel(JLabel label, double totalEmission) {
        if (totalEmission < 250) {
            label.setText("LOW ESTIMATE");
            label.setForeground(new Color(25, 112, 75));
            label.setBackground(new Color(226, 244, 234));
        } else if (totalEmission < 600) {
            label.setText("MODERATE ESTIMATE");
            label.setForeground(new Color(139, 94, 20));
            label.setBackground(new Color(250, 241, 218));
        } else {
            label.setText("HIGH ESTIMATE");
            label.setForeground(new Color(155, 54, 54));
            label.setBackground(new Color(250, 230, 228));
        }
    }

    private JLabel createSectionEyebrow(String text) {
        JLabel label = new JLabel(text);
        label.setFont(new Font("SansSerif", Font.BOLD, 12));
        label.setForeground(PRIMARY);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private JLabel createCardTitle(String text) {
        JLabel label = new JLabel(text);
        label.setFont(new Font("SansSerif", Font.BOLD, 20));
        label.setForeground(TEXT);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private JLabel createBreakdownValue() {
        JLabel label = new JLabel("--");
        label.setFont(new Font("SansSerif", Font.BOLD, 13));
        label.setForeground(TEXT);
        return label;
    }

    private JPanel createBreakdownRow(String labelText, JLabel value) {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.setBorder(new EmptyBorder(11, 0, 11, 0));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        JLabel label = new JLabel(labelText);
        label.setFont(new Font("SansSerif", Font.PLAIN, 13));
        label.setForeground(MUTED_TEXT);
        row.add(label, BorderLayout.WEST);
        row.add(value, BorderLayout.EAST);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        return row;
    }

    private JSeparator createDivider() {
        JSeparator divider = new JSeparator();
        divider.setForeground(FIELD_BORDER);
        divider.setAlignmentX(Component.LEFT_ALIGNMENT);
        return divider;
    }

    private JPanel createLabeledControl(String labelText, JComponent control) {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        JLabel label = createFieldLabel(labelText);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        control.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(label);
        panel.add(Box.createVerticalStrut(7));
        panel.add(control);
        return panel;
    }

    private void showAverageWindow() {
        JFrame avgFrame = new JFrame("Yearly Average - Ecometer");
        avgFrame.setSize(520, 420);
        avgFrame.setLocationRelativeTo(frame);
        avgFrame.setLayout(new BorderLayout(0, 16));
        avgFrame.getContentPane().setBackground(PAGE_BACKGROUND);
        avgFrame.getRootPane().setBorder(new EmptyBorder(22, 24, 22, 24));

        JTextArea output = new JTextArea();
        output.setEditable(false);
        output.setFont(new Font("SansSerif", Font.PLAIN, 15));
        output.setForeground(TEXT);
        output.setBackground(CARD_BACKGROUND);
        output.setBorder(new EmptyBorder(16, 18, 16, 18));
        JScrollPane outputScroll = new JScrollPane(output);
        outputScroll.setBorder(BorderFactory.createLineBorder(FIELD_BORDER));
        avgFrame.add(outputScroll, BorderLayout.CENTER);

        JComboBox<String> yearCombo = new JComboBox<>(availableYears());
        yearCombo.setSelectedItem(String.valueOf(java.time.Year.now().getValue()));
        yearCombo.setFont(new Font("SansSerif", Font.PLAIN, 14));
        yearCombo.setForeground(TEXT);
        yearCombo.setBackground(Color.WHITE);
        yearCombo.setBorder(BorderFactory.createLineBorder(FIELD_BORDER, 1, true));
        yearCombo.setPreferredSize(new Dimension(150, 40));
        JButton calcBtn = createButton("Calculate average", PRIMARY);
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        top.setOpaque(false);
        top.add(createFieldLabel("Year"));
        top.add(yearCombo);
        top.add(calcBtn);
        avgFrame.add(top, BorderLayout.NORTH);

        calcBtn.addActionListener(e -> {
            String ystr = (String) yearCombo.getSelectedItem();
            if (ystr == null) {
                JOptionPane.showMessageDialog(avgFrame, "Please select a year.");
                return;
            }
            int year;
            try {
                year = Integer.parseInt(ystr);
            } catch (NumberFormatException nfe) {
                JOptionPane.showMessageDialog(avgFrame, "Please enter a valid numeric year (e.g., 2025).");
                return;
            }
            int currentYear = java.time.Year.now().getValue();
            if (year < 1900 || year > currentYear + 1) {
                JOptionPane.showMessageDialog(avgFrame, "Please enter a realistic year between 1900 and " + (currentYear + 1) + ".");
                return;
            }
            String result = getYearlyAverage(year);
            output.setText(result);
        });

        avgFrame.setVisible(true);
    }

    private String getYearlyAverage(int year) {
        StringBuilder sb = new StringBuilder();
        try {
            DefaultTableModel history = loadHistoryModel();
            double sum = 0;
            int count = 0;
            for (int row = 0; row < history.getRowCount(); row++) {
                if ((Integer) history.getValueAt(row, 1) == year) {
                    sb.append(String.format("%-10s : %.2f kg CO₂%n",
                            history.getValueAt(row, 0), history.getValueAt(row, 6)));
                    sum += (Double) history.getValueAt(row, 6);
                    count++;
                }
            }
            if (count == 0) return "No records found for " + year;
            sb.append("\n-----------------------------\n");
            sb.append(String.format("Average Emission: %.2f kg CO₂", sum / count));
        } catch (Exception ex) {
            return "Unable to load emission records: " + ex.getMessage();
        }
        return sb.toString();
    }

    private void showHistoryWindow() {
        JFrame historyFrame = new JFrame("Emission History - Ecometer");
        historyFrame.setSize(850, 480);
        historyFrame.setLocationRelativeTo(frame);
        historyFrame.setLayout(new BorderLayout(0, 14));
        historyFrame.getContentPane().setBackground(PAGE_BACKGROUND);
        historyFrame.getRootPane().setBorder(new EmptyBorder(22, 24, 22, 24));

        JLabel title = new JLabel("Your calculation history");
        title.setFont(new Font("SansSerif", Font.BOLD, 22));
        title.setForeground(TEXT);
        JLabel subtitle = new JLabel("Review your saved monthly footprint estimates.");
        subtitle.setFont(new Font("SansSerif", Font.PLAIN, 13));
        subtitle.setForeground(MUTED_TEXT);
        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.add(title);
        header.add(Box.createVerticalStrut(5));
        header.add(subtitle);
        historyFrame.add(header, BorderLayout.NORTH);

        JTable table;
        try {
            table = new JTable(loadHistoryModel());
        } catch (SQLException | ClassNotFoundException ex) {
            JOptionPane.showMessageDialog(frame, "Unable to load history: " + ex.getMessage(),
                    "History unavailable", JOptionPane.ERROR_MESSAGE);
            return;
        }
        styleHistoryTable(table);
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(BorderFactory.createLineBorder(FIELD_BORDER));
        historyFrame.add(scrollPane, BorderLayout.CENTER);

        JButton refreshButton = createButton("Refresh", PRIMARY);
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        footer.setOpaque(false);
        footer.add(refreshButton);
        historyFrame.add(footer, BorderLayout.SOUTH);
        refreshButton.addActionListener(e -> {
            try {
                table.setModel(loadHistoryModel());
                styleHistoryTable(table);
            } catch (SQLException | ClassNotFoundException ex) {
                JOptionPane.showMessageDialog(historyFrame, "Unable to refresh history: " + ex.getMessage(),
                        "History unavailable", JOptionPane.ERROR_MESSAGE);
            }
        });

        historyFrame.setVisible(true);
    }

    private DefaultTableModel loadHistoryModel() throws SQLException, ClassNotFoundException {
        Class.forName("com.mysql.cj.jdbc.Driver");
        String[] columns = {"Month", "Year", "Car (km)", "Electricity (kWh)",
                "Meat meals/week", "Flights/month", "Total (kg CO₂)"};
        DefaultTableModel model = new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASSWORD)) {
            Set<String> cols = new HashSet<>();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?")) {
                ps.setString(1, conn.getCatalog());
                ps.setString(2, "user_emissions");
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) cols.add(rs.getString(1).toLowerCase(Locale.ROOT));
                }
            }
            if (cols.isEmpty()) {
                throw new SQLException("The table 'user_emissions' does not exist in the database.");
            }

            boolean hasUserId = cols.contains("user_id");
            String usernameColumn = null;
            for (String candidate : new String[]{"user_name", "username", "user"}) {
                if (cols.contains(candidate)) {
                    usernameColumn = candidate;
                    break;
                }
            }
            if (!hasUserId && usernameColumn == null) {
                throw new SQLException("Could not determine the user column in 'user_emissions'.");
            }

            String filter;
            Integer userId = null;
            if (hasUserId) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT id FROM user_data WHERE user_name = ? LIMIT 1")) {
                    ps.setString(1, currentUser);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) userId = rs.getInt(1);
                    }
                }
                if (userId == null) {
                    throw new SQLException("Could not find the signed-in user in 'user_data'.");
                }
                filter = "user_id = ?";
            } else {
                filter = usernameColumn + " = ?";
            }

            String query = "SELECT month, year, car_km, electricity_kwh, meat_meals, flights, total_emission "
                    + "FROM user_emissions WHERE " + filter + " ORDER BY year DESC";
            List<Object[]> rows = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(query)) {
                if (hasUserId) ps.setInt(1, userId);
                else ps.setString(1, currentUser);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        rows.add(new Object[]{
                                formatMonth(rs.getString("month")),
                                rs.getInt("year"),
                                rs.getDouble("car_km"),
                                rs.getDouble("electricity_kwh"),
                                rs.getDouble("meat_meals"),
                                rs.getDouble("flights"),
                                rs.getDouble("total_emission")
                        });
                    }
                }
            }

            rows.sort((first, second) -> {
                int yearOrder = Integer.compare((Integer) second[1], (Integer) first[1]);
                return yearOrder != 0 ? yearOrder
                        : Integer.compare(monthNumber((String) second[0]), monthNumber((String) first[0]));
            });
            for (Object[] row : rows) model.addRow(row);
        }
        return model;
    }

    private void styleHistoryTable(JTable table) {
        table.setFont(new Font("SansSerif", Font.PLAIN, 13));
        table.setForeground(TEXT);
        table.setBackground(CARD_BACKGROUND);
        table.setRowHeight(28);
        table.setFillsViewportHeight(true);
        table.setGridColor(FIELD_BORDER);
        table.setSelectionBackground(new Color(222, 241, 229));
        table.setSelectionForeground(TEXT);
        table.setShowVerticalLines(false);
        table.getTableHeader().setFont(new Font("SansSerif", Font.BOLD, 13));
        table.getTableHeader().setBackground(new Color(231, 241, 236));
        table.getTableHeader().setForeground(TEXT);
        table.getTableHeader().setPreferredSize(new Dimension(0, 36));
        table.getTableHeader().setReorderingAllowed(false);
        for (int column = 0; column < table.getColumnCount(); column++) {
            final int columnIndex = column;
            table.getColumnModel().getColumn(column).setCellRenderer(new DefaultTableCellRenderer() {
                @Override
                public Component getTableCellRendererComponent(JTable source, Object value,
                                                               boolean selected, boolean focused,
                                                               int row, int viewColumn) {
                    Component cell = super.getTableCellRendererComponent(
                            source, value, selected, focused, row, viewColumn);
                    if (!selected) {
                        cell.setBackground(row % 2 == 0 ? CARD_BACKGROUND : PAGE_BACKGROUND);
                    }
                    setHorizontalAlignment(columnIndex >= 2 ? SwingConstants.RIGHT : SwingConstants.LEFT);
                    setBorder(new EmptyBorder(0, 10, 0, 10));
                    return cell;
                }
            });
        }
    }

    private String formatMonth(String month) {
        try {
            int monthNumber = Integer.parseInt(month);
            if (monthNumber >= 1 && monthNumber <= 12) {
                return java.time.Month.of(monthNumber).getDisplayName(
                        java.time.format.TextStyle.FULL, Locale.ENGLISH);
            }
        } catch (NumberFormatException ignored) {
            // Month names are already display-ready.
        }
        return month;
    }

    private int monthNumber(String month) {
        try {
            int number = Integer.parseInt(month);
            return number >= 1 && number <= 12 ? number : 0;
        } catch (NumberFormatException ignored) {
            for (int index = 1; index <= 12; index++) {
                if (java.time.Month.of(index).getDisplayName(
                        java.time.format.TextStyle.FULL, Locale.ENGLISH).equalsIgnoreCase(month)) {
                    return index;
                }
            }
            return 0;
        }
    }

    private void addInputRow(JPanel panel, String labelText, JComponent field) {
        JLabel label = createFieldLabel(labelText);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(label);
        panel.add(Box.createVerticalStrut(5));
        panel.add(field);
        panel.add(Box.createVerticalStrut(7));
    }

    private JPanel createCard() {
        JPanel card = new RoundedCardPanel();
        card.setBackground(CARD_BACKGROUND);
        card.setOpaque(false);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(226, 235, 230), 1, true),
                new EmptyBorder(1, 1, 1, 1)));
        return card;
    }

    private JScrollPane createCardScrollPane(JPanel card) {
        JScrollPane scrollPane = new JScrollPane(card,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.setBorder(null);
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.getVerticalScrollBar().setUnitIncrement(24);
        return scrollPane;
    }

    private class RoundedCardPanel extends JPanel implements Scrollable {
        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g2 = (Graphics2D) graphics.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(new Color(28, 66, 50, 16));
            g2.fillRoundRect(2, 4, getWidth() - 4, getHeight() - 5, 22, 22);
            g2.setColor(CARD_BACKGROUND);
            g2.fillRoundRect(0, 0, getWidth() - 3, getHeight() - 6, 22, 22);
            g2.dispose();
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 24;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return Math.max(24, (orientation == SwingConstants.VERTICAL
                    ? visibleRect.height : visibleRect.width) - 24);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    private JLabel createFieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(new Font("SansSerif", Font.BOLD, 13));
        label.setForeground(TEXT);
        return label;
    }

    private void styleTextField(JTextField field) {
        field.setFont(new Font("SansSerif", Font.PLAIN, 15));
        field.setForeground(TEXT);
        field.setBackground(Color.WHITE);
        field.setCaretColor(PRIMARY);
        field.setSelectionColor(new Color(208, 235, 220));
        setTextFieldBorder(field, FIELD_BORDER);
        field.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent event) {
                setTextFieldBorder(field, PRIMARY);
            }

            @Override
            public void focusLost(java.awt.event.FocusEvent event) {
                setTextFieldBorder(field, FIELD_BORDER);
            }
        });
        field.setPreferredSize(new Dimension(220, 44));
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
    }

    private void stylePasswordField(JPasswordField field) {
        field.setFont(new Font("SansSerif", Font.PLAIN, 15));
        field.setForeground(TEXT);
        field.setBackground(Color.WHITE);
        field.setCaretColor(PRIMARY);
        field.setSelectionColor(new Color(208, 235, 220));
        field.setBorder(new EmptyBorder(9, 11, 9, 5));
    }

    private JPanel createPasswordEntry(JPasswordField passwordField) {
        char echoChar = passwordField.getEchoChar();
        JPanel entry = new JPanel(new BorderLayout());
        entry.setBackground(Color.WHITE);
        entry.setBorder(createPasswordEntryBorder(FIELD_BORDER));

        JButton visibilityButton = new JButton(new EyeIcon(false));
        visibilityButton.setToolTipText("Show password");
        visibilityButton.getAccessibleContext().setAccessibleName("Show password");
        visibilityButton.setPreferredSize(new Dimension(44, 40));
        visibilityButton.setBackground(Color.WHITE);
        visibilityButton.setContentAreaFilled(false);
        visibilityButton.setBorderPainted(false);
        visibilityButton.setFocusPainted(false);
        visibilityButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        entry.add(passwordField, BorderLayout.CENTER);
        entry.add(visibilityButton, BorderLayout.EAST);
        entry.setPreferredSize(new Dimension(420, 54));
        entry.setMaximumSize(new Dimension(Integer.MAX_VALUE, 54));

        Runnable updateBorder = () -> entry.setBorder(createPasswordEntryBorder(
                passwordField.hasFocus() || visibilityButton.hasFocus() ? PRIMARY : FIELD_BORDER));
        java.awt.event.FocusAdapter focusAdapter = new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent event) {
                updateBorder.run();
            }

            @Override
            public void focusLost(java.awt.event.FocusEvent event) {
                SwingUtilities.invokeLater(updateBorder);
            }
        };
        passwordField.addFocusListener(focusAdapter);
        visibilityButton.addFocusListener(focusAdapter);
        visibilityButton.addActionListener(event -> {
            boolean showPassword = passwordField.getEchoChar() != 0;
            passwordField.setEchoChar(showPassword ? (char) 0 : echoChar);
            visibilityButton.setIcon(new EyeIcon(showPassword));
            visibilityButton.setToolTipText(showPassword ? "Hide password" : "Show password");
            visibilityButton.getAccessibleContext().setAccessibleName(
                    showPassword ? "Hide password" : "Show password");
        });
        return entry;
    }

    private javax.swing.border.Border createPasswordEntryBorder(Color color) {
        return BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(color, 1, true),
                new EmptyBorder(1, 1, 1, 1));
    }

    private void setTextFieldBorder(JTextField field, Color color) {
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(color, 1, true),
                new EmptyBorder(9, 11, 9, 11)));
    }

    private static class EyeIcon implements Icon {
        private final boolean crossedOut;

        private EyeIcon(boolean crossedOut) {
            this.crossedOut = crossedOut;
        }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g2 = (Graphics2D) graphics.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(MUTED_TEXT);
            g2.setStroke(new BasicStroke(1.6f));

            java.awt.geom.Path2D eye = new java.awt.geom.Path2D.Double();
            eye.moveTo(x + 1, y + 8);
            eye.curveTo(x + 5, y + 2, x + 15, y + 2, x + 19, y + 8);
            eye.curveTo(x + 15, y + 14, x + 5, y + 14, x + 1, y + 8);
            g2.draw(eye);
            g2.fillOval(x + 7, y + 5, 6, 6);
            if (crossedOut) {
                g2.drawLine(x + 2, y + 14, x + 18, y + 2);
            }
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return 20;
        }

        @Override
        public int getIconHeight() {
            return 16;
        }
    }

    private JButton createButton(String text, Color background) {
        JButton button = new JButton(text) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g2 = (Graphics2D) graphics.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color fill = getModel().isPressed() ? background.darker()
                        : getModel().isRollover() ? background.brighter() : background;
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                if (background.equals(CARD_BACKGROUND)) {
                    g2.setColor(FIELD_BORDER);
                    g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                }
                g2.dispose();
                super.paintComponent(graphics);
            }
        };
        button.setFont(new Font("SansSerif", Font.BOLD, 14));
        button.setBackground(background);
        button.setForeground(background.equals(CARD_BACKGROUND) ? PRIMARY : Color.WHITE);
        button.setFocusPainted(false);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setOpaque(false);
        button.setRolloverEnabled(true);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(BorderFactory.createEmptyBorder(12, 19, 12, 19));
        return button;
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(CarbonCalculatorApp::new);
    }
}
