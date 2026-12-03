package SocialNetwork.controller;

import SocialNetwork.domain.Utilizator;
import SocialNetwork.repository.RepositoryException;
import SocialNetwork.service.RaportService;
import SocialNetwork.service.RaportService.ActivityRecord;
import SocialNetwork.service.RaportService.FriendSuggestion;
import SocialNetwork.service.RaportService.RequestStatusStat;
import SocialNetwork.service.RaportService.StatisticsReport;
import SocialNetwork.service.RaportService.UserStat;
import SocialNetwork.service.ServiceException;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Alert;
import javafx.scene.control.CheckBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.stage.Stage;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

/**
 * JavaFX controller for the Reports dialog window containing tabs for all four analytical reports:
 * <ul>
 *     <li>R1: Activity history within a date interval</li>
 *     <li>R2: Top N users by number of friends</li>
 *     <li>R3: Friend suggestions ordered by mutual friend count</li>
 *     <li>R4: Request status distribution ({@link PieChart}) and monthly friendships ({@link BarChart})</li>
 * </ul>
 */
public class ReportsController {
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @FXML
    private Label currentUserLabel;

    @FXML
    private DatePicker fromDatePicker;

    @FXML
    private DatePicker toDatePicker;

    @FXML
    private TableView<ActivityRecord> historyTable;

    @FXML
    private TableColumn<ActivityRecord, String> historyDateColumn;

    @FXML
    private TableColumn<ActivityRecord, String> historyTypeColumn;

    @FXML
    private TableColumn<ActivityRecord, String> historyUserColumn;

    @FXML
    private TableColumn<ActivityRecord, String> historyStatusColumn;

    @FXML
    private Spinner<Integer> topNSpinner;

    @FXML
    private TableView<UserStat> topNTable;

    @FXML
    private TableColumn<UserStat, Integer> topRankColumn;

    @FXML
    private TableColumn<UserStat, Long> topIdColumn;

    @FXML
    private TableColumn<UserStat, String> topFirstNameColumn;

    @FXML
    private TableColumn<UserStat, String> topLastNameColumn;

    @FXML
    private TableColumn<UserStat, Long> topFriendsCountColumn;

    @FXML
    private TableView<FriendSuggestion> suggestionsTable;

    @FXML
    private TableColumn<FriendSuggestion, Long> suggestionIdColumn;

    @FXML
    private TableColumn<FriendSuggestion, String> suggestionFirstNameColumn;

    @FXML
    private TableColumn<FriendSuggestion, String> suggestionLastNameColumn;

    @FXML
    private TableColumn<FriendSuggestion, Long> suggestionMutualColumn;

    @FXML
    private CheckBox currentUserOnlyCheckBox;

    @FXML
    private PieChart requestsPieChart;

    @FXML
    private Label requestSummaryLabel;

    @FXML
    private BarChart<String, Number> monthlyBarChart;

    private final ObservableList<ActivityRecord> historyModel = FXCollections.observableArrayList();
    private final ObservableList<UserStat> topNModel = FXCollections.observableArrayList();
    private final ObservableList<FriendSuggestion> suggestionsModel = FXCollections.observableArrayList();

    private RaportService raportService;
    private Stage dialogStage;
    private Utilizator currentUser;

    /**
     * Initializes table cell value factories, status cell styling, and input control defaults.
     */
    @FXML
    private void initialize() {
        historyDateColumn.setCellValueFactory(cellData -> {
            var date = cellData.getValue().date();
            return new SimpleStringProperty(date != null ? date.format(DATE_TIME_FORMATTER) : "");
        });
        historyTypeColumn.setCellValueFactory(cellData ->
                new SimpleStringProperty(cellData.getValue().type().getDisplayLabel()));
        historyUserColumn.setCellValueFactory(cellData ->
                new SimpleStringProperty(formatUser(cellData.getValue().otherUser())));
        historyStatusColumn.setCellValueFactory(cellData ->
                new SimpleStringProperty(cellData.getValue().status()));
        historyStatusColumn.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("status-pending", "status-approved", "status-rejected");
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(item);
                    switch (item) {
                        case "PENDING" -> getStyleClass().add("status-pending");
                        case "APPROVED", "Activă" -> getStyleClass().add("status-approved");
                        case "REJECTED" -> getStyleClass().add("status-rejected");
                        default -> {
                        }
                    }
                }
            }
        });
        historyTable.setItems(historyModel);

        topNSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 1000, 5));

        topRankColumn.setCellValueFactory(cellData ->
                new SimpleObjectProperty<>(topNModel.indexOf(cellData.getValue()) + 1));
        topIdColumn.setCellValueFactory(cellData ->
                new SimpleObjectProperty<>(cellData.getValue().user().getId()));
        topFirstNameColumn.setCellValueFactory(cellData ->
                new SimpleStringProperty(cellData.getValue().user().getFirstName()));
        topLastNameColumn.setCellValueFactory(cellData ->
                new SimpleStringProperty(cellData.getValue().user().getLastName()));
        topFriendsCountColumn.setCellValueFactory(cellData ->
                new SimpleObjectProperty<>(cellData.getValue().nrPrieteni()));
        topNTable.setItems(topNModel);

        suggestionIdColumn.setCellValueFactory(cellData ->
                new SimpleObjectProperty<>(cellData.getValue().user().getId()));
        suggestionFirstNameColumn.setCellValueFactory(cellData ->
                new SimpleStringProperty(cellData.getValue().user().getFirstName()));
        suggestionLastNameColumn.setCellValueFactory(cellData ->
                new SimpleStringProperty(cellData.getValue().user().getLastName()));
        suggestionMutualColumn.setCellValueFactory(cellData ->
                new SimpleObjectProperty<>(cellData.getValue().nrPrieteniComuni()));
        suggestionsTable.setItems(suggestionsModel);

        fromDatePicker.setValue(LocalDate.now().minusMonths(1));
        toDatePicker.setValue(LocalDate.now());
    }

    /**
     * Injects the {@link RaportService}, dialog {@link Stage}, and currently selected {@link Utilizator}.
     *
     * @param raportService the service calculating all reports
     * @param dialogStage   the stage hosting the reports window
     * @param currentUser   the currently selected user in the main window, or {@code null} if none is selected
     */
    public void setService(RaportService raportService, Stage dialogStage, Utilizator currentUser) {
        this.raportService = raportService;
        this.dialogStage = dialogStage;
        this.currentUser = currentUser;

        if (currentUser != null) {
            currentUserLabel.setText("Utilizator curent: " + formatUser(currentUser));
        } else {
            currentUserLabel.setText("Utilizator curent: neselectat");
        }
    }

    /**
     * Generates the R1 chronological activity history report for the selected period and current user.
     * Displays a {@link MessageAlert} when the user is missing, dates are invalid, or the report is empty.
     */
    @FXML
    private void handleGenerateHistory() {
        if (currentUser == null) {
            MessageAlert.showErrorMessage(getStage(), "Selectați un utilizator curent din tabelul principal!");
            return;
        }

        LocalDate fromDate = fromDatePicker.getValue();
        LocalDate toDate = toDatePicker.getValue();
        if (fromDate == null || toDate == null) {
            MessageAlert.showErrorMessage(getStage(), "Selectați ambele date (De la și Până la)!");
            return;
        }
        if (fromDate.isAfter(toDate)) {
            MessageAlert.showErrorMessage(getStage(), "Perioadă invalidă: data de început este după data de sfârșit!");
            return;
        }

        try {
            List<ActivityRecord> items = raportService.getActivityHistory(currentUser.getId(), fromDate, toDate);
            historyModel.setAll(items);
            if (items.isEmpty()) {
                MessageAlert.showMessage(
                        getStage(),
                        Alert.AlertType.INFORMATION,
                        "Raport gol",
                        "Nu există prietenii sau cereri de prietenie în perioada selectată."
                );
            }
        } catch (IllegalArgumentException | RepositoryException | ServiceException e) {
            MessageAlert.showErrorMessage(getStage(), e.getMessage());
        }
    }

    /**
     * Generates the R2 Top N users report ranked by friend count and alphabetically on ties.
     * Validates spinner text input and shows a {@link MessageAlert} on invalid input or empty results.
     */
    @FXML
    private void handleGenerateTopN() {
        int n;
        try {
            String rawText = topNSpinner.getEditor().getText();
            n = Integer.parseInt(rawText != null ? rawText.trim() : "");
            if (n <= 0) {
                MessageAlert.showErrorMessage(getStage(), "Valoarea N trebuie să fie un număr întreg strict pozitiv!");
                return;
            }
            topNSpinner.getValueFactory().setValue(n);
        } catch (NumberFormatException e) {
            MessageAlert.showErrorMessage(getStage(), "Introduceți un număr întreg valid pentru N!");
            return;
        }

        try {
            List<UserStat> stats = raportService.getTopUsersByFriends(n);
            topNModel.setAll(stats);
            if (stats.isEmpty()) {
                MessageAlert.showMessage(
                        getStage(),
                        Alert.AlertType.INFORMATION,
                        "Raport gol",
                        "Nu există utilizatori înregistrați pentru a genera topul."
                );
            }
        } catch (IllegalArgumentException | RepositoryException | ServiceException e) {
            MessageAlert.showErrorMessage(getStage(), e.getMessage());
        }
    }

    /**
     * Generates the R3 friend suggestions report (friends of friends) for the current user.
     * Shows a {@link MessageAlert} if no user is selected or no suggestions are available.
     */
    @FXML
    private void handleGenerateSuggestions() {
        if (currentUser == null) {
            MessageAlert.showErrorMessage(getStage(), "Selectați un utilizator curent din tabelul principal!");
            return;
        }

        try {
            List<FriendSuggestion> suggestions = raportService.getFriendSuggestions(currentUser.getId());
            suggestionsModel.setAll(suggestions);
            if (suggestions.isEmpty()) {
                MessageAlert.showMessage(
                        getStage(),
                        Alert.AlertType.INFORMATION,
                        "Raport gol",
                        "Nu există sugestii de prietenie pentru " + currentUser.getFirstName() + " " + currentUser.getLastName() + "."
                );
            }
        } catch (IllegalArgumentException | RepositoryException | ServiceException e) {
            MessageAlert.showErrorMessage(getStage(), e.getMessage());
        }
    }

    /**
     * Generates the R4 statistics report, populating the {@link PieChart} for request statuses
     * and the {@link BarChart} for monthly new friendships.
     */
    @FXML
    private void handleGenerateStatistics() {
        boolean userOnly = currentUserOnlyCheckBox.isSelected();
        if (userOnly && currentUser == null) {
            MessageAlert.showErrorMessage(getStage(), "Selectați un utilizator curent din tabelul principal!");
            return;
        }

        try {
            StatisticsReport report = userOnly
                    ? raportService.getStatisticsForUser(currentUser.getId())
                    : raportService.getStatistics();

            long totalRequests = report.requestStats().stream()
                    .mapToLong(RequestStatusStat::count)
                    .sum();

            if (totalRequests == 0 && report.monthlyFriendships().isEmpty()) {
                requestsPieChart.setData(FXCollections.emptyObservableList());
                monthlyBarChart.getData().clear();
                requestSummaryLabel.setText("Nu există cereri sau prietenii înregistrate.");
                MessageAlert.showMessage(
                        getStage(),
                        Alert.AlertType.INFORMATION,
                        "Raport gol",
                        "Nu există date statistice disponibile pentru selecția curentă."
                );
                return;
            }

            List<PieChart.Data> pieData = report.requestStats().stream()
                    .filter(stat -> stat.count() > 0)
                    .map(stat -> new PieChart.Data(stat.status().name() + " (" + stat.count() + ")", stat.count()))
                    .collect(Collectors.toList());
            requestsPieChart.setData(FXCollections.observableArrayList(pieData));

            String summaryText = report.requestStats().stream()
                    .map(stat -> stat.status().name() + ": " + stat.count())
                    .collect(Collectors.joining("  |  "));
            requestSummaryLabel.setText(summaryText);

            if (report.monthlyFriendships().isEmpty()) {
                monthlyBarChart.getData().clear();
            } else {
                XYChart.Series<String, Number> series = new XYChart.Series<>();
                series.setName("Prietenii noi");
                List<XYChart.Data<String, Number>> barData = report.monthlyFriendships().stream()
                        .map(stat -> new XYChart.Data<String, Number>(stat.month().toString(), stat.count()))
                        .collect(Collectors.toList());
                series.getData().setAll(barData);
                monthlyBarChart.getData().setAll(List.of(series));
            }
        } catch (IllegalArgumentException | RepositoryException | ServiceException e) {
            MessageAlert.showErrorMessage(getStage(), e.getMessage());
        }
    }

    /**
     * Formats a {@link Utilizator} for display as {@code FirstName LastName (ID: id)}.
     *
     * @param user the user to format
     * @return formatted string representation, or {@code "-"} if {@code null}
     */
    private String formatUser(Utilizator user) {
        if (user == null) {
            return "-";
        }
        return user.getFirstName() + " " + user.getLastName() + " (ID: " + user.getId() + ")";
    }

    /**
     * Returns the {@link Stage} hosting this reports window.
     *
     * @return the dialog {@link Stage}
     */
    private Stage getStage() {
        if (dialogStage != null) {
            return dialogStage;
        }
        if (currentUserLabel != null && currentUserLabel.getScene() != null
                && currentUserLabel.getScene().getWindow() instanceof Stage stage) {
            return stage;
        }
        return null;
    }
}
