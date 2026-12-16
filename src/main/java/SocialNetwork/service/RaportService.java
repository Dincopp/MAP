package SocialNetwork.service;

import SocialNetwork.domain.CererePrietenie;
import SocialNetwork.domain.FriendRequestStatus;
import SocialNetwork.domain.Friendship;
import SocialNetwork.domain.Tuple;
import SocialNetwork.domain.Utilizator;
import SocialNetwork.repository.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.chrono.ChronoLocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * Service responsible for generating analytical reports over the social network
 * using Java Stream API and immutable record DTOs.
 * <p>
 * Supports four report types:
 * <ul>
 *     <li>R1: Chronological activity history (friendships and sent/received friend requests) in a date range.</li>
 *     <li>R2: Top N users ranked by number of friends (tie-broken alphabetically by name).</li>
 *     <li>R3: Friend suggestions (friends of friends) ranked by mutual friends count.</li>
 *     <li>R4: Network or user-scoped statistics (friend requests by status and new friendships by month).</li>
 * </ul>
 */
public class RaportService {
    private final Repository<Long, Utilizator> userRepo;
    private final Repository<Tuple<Long, Long>, Friendship> friendshipRepo;
    private final Repository<Long, CererePrietenie> requestRepo;

    /**
     * Categorizes an activity entry in the user's chronological history report (R1).
     */
    public enum ActivityType {
        /**
         * A friendship established during the selected period.
         */
        FRIENDSHIP_CREATED("Prietenie creată"),

        /**
         * A friend request sent by the current user during the selected period.
         */
        REQUEST_SENT("Cerere trimisă"),

        /**
         * A friend request received by the current user during the selected period.
         */
        REQUEST_RECEIVED("Cerere primită");

        private final String displayLabel;

        ActivityType(String displayLabel) {
            this.displayLabel = displayLabel;
        }

        /**
         * Returns the localized display label for this activity type.
         *
         * @return human-readable activity label
         */
        public String getDisplayLabel() {
            return displayLabel;
        }
    }

    /**
     * Record representing a single chronological event in a user's activity history (R1).
     *
     * @param date      timestamp when the friendship or request occurred
     * @param type      category of activity (friendship created, request sent, or request received)
     * @param otherUser the other user involved in the friendship or request, or {@code null} if unavailable
     * @param status    status label of the event (e.g., {@code PENDING}, {@code APPROVED}, {@code REJECTED}, or {@code Activă})
     */
    public record ActivityRecord(LocalDateTime date, ActivityType type, Utilizator otherUser, String status) {
    }

    /**
     * Record representing a user and their total number of friends for the Top N report (R2).
     *
     * @param user       the user entity
     * @param nrPrieteni total number of friends of the user
     */
    public record UserStat(Utilizator user, long nrPrieteni) {
    }

    /**
     * Record representing a friend suggestion along with the mutual friends count (R3).
     *
     * @param user              the suggested user who is a friend of a friend
     * @param nrPrieteniComuni  number of mutual friends shared with the target user
     */
    public record FriendSuggestion(Utilizator user, long nrPrieteniComuni) {
    }

    /**
     * Record representing the count of friend requests for a specific {@link FriendRequestStatus} (R4).
     *
     * @param status the friend request status
     * @param count  number of requests with this status
     */
    public record RequestStatusStat(FriendRequestStatus status, long count) {
    }

    /**
     * Record representing the number of friendships created in a calendar month (R4).
     *
     * @param month the year and month when the friendships were created
     * @param count number of friendships established during that month
     */
    public record MonthlyFriendshipStat(YearMonth month, long count) {
    }

    /**
     * Aggregated statistics report containing request counts per status and new friendships per month (R4).
     *
     * @param requestStats       list of request counts grouped by status
     * @param monthlyFriendships chronological list of friendship counts grouped by month
     */
    public record StatisticsReport(List<RequestStatusStat> requestStats,
                                   List<MonthlyFriendshipStat> monthlyFriendships) {
    }

    /**
     * Constructs a {@code RaportService} backed by the user, friendship, and friend request repositories.
     *
     * @param userRepo       repository for users
     * @param friendshipRepo repository for friendships
     * @param requestRepo    repository for friend requests
     */
    public RaportService(Repository<Long, Utilizator> userRepo,
                         Repository<Tuple<Long, Long>, Friendship> friendshipRepo,
                         Repository<Long, CererePrietenie> requestRepo) {
        this.userRepo = userRepo;
        this.friendshipRepo = friendshipRepo;
        this.requestRepo = requestRepo;
    }

    /**
     * Generates the chronological activity history (R1) for the given user between {@code fromDate} and {@code toDate}
     * (inclusive), combining friendships created and friend requests sent or received.
     *
     * @param userId   the ID of the user whose history is queried
     * @param fromDate the start date of the period (inclusive)
     * @param toDate   the end date of the period (inclusive)
     * @return chronologically sorted list of {@link ActivityRecord} entries
     * @throws IllegalArgumentException if any argument is {@code null}, {@code fromDate} is after {@code toDate},
     *                                  or the user does not exist
     */
    public List<ActivityRecord> getActivityHistory(Long userId, LocalDate fromDate, LocalDate toDate) {
        if (userId == null) {
            throw new IllegalArgumentException("User ID cannot be null!");
        }
        if (fromDate == null || toDate == null) {
            throw new IllegalArgumentException("Ambele date (De la și Până la) trebuie completate!");
        }
        if (fromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("Perioadă invalidă: data de început nu poate fi după data de sfârșit!");
        }

        Map<Long, Utilizator> usersById = loadUsersById();
        if (!usersById.containsKey(userId)) {
            throw new IllegalArgumentException("Utilizatorul cu ID " + userId + " nu există!");
        }

        LocalDateTime start = fromDate.atStartOfDay();
        LocalDateTime end = toDate.atTime(LocalTime.MAX);

        Stream<ActivityRecord> friendshipActivities = StreamSupport.stream(friendshipRepo.findAll().spliterator(), false)
                .filter(f->userId.equals(f.getIdUser1())||userId.equals(f.getIdUser2()))
                .filter(f->f.getDate()!=null && !f.getDate().isBefore(start) && !f.getDate().isAfter(end))
                .map(f -> {
                    Long otherId = userId.equals(f.getIdUser1()) ? f.getIdUser2() : f.getIdUser1();
                    return new ActivityRecord(
                            f.getDate(),
                            ActivityType.FRIENDSHIP_CREATED,
                            usersById.get(otherId),
                            "Activa"
                    );
                });

        Stream<ActivityRecord> requestActivities = StreamSupport.stream(requestRepo.findAll().spliterator(), false)
                .filter(r -> userId.equals(r.getFrom()) || userId.equals(r.getTo()))
                .filter(r -> r.getDate() != null && !r.getDate().isBefore(start) && !r.getDate().isAfter(end))
                .map(r -> {
                    boolean sent = userId.equals(r.getFrom());
                    Long otherId = sent ? r.getTo() : r.getFrom();
                    ActivityType type = sent ? ActivityType.REQUEST_SENT : ActivityType.REQUEST_RECEIVED;
                    String status = r.getStatus() != null ? r.getStatus().name() : "";
                    return new ActivityRecord(r.getDate(), type, usersById.get(otherId), status);
                });

        return Stream.concat(friendshipActivities, requestActivities)
                .sorted(Comparator.comparing(ActivityRecord::date))
                .collect(Collectors.toList());
    }

    /**
     * Generates the Top N users report (R2), ordered descending by friend count and, on ties,
     * alphabetically by last name and then first name.
     *
     * @param n maximum number of users to include (must be strictly positive)
     * @return list of at most {@code n} {@link UserStat} records
     * @throws IllegalArgumentException if {@code n <= 0}
     */
    public List<UserStat> getTopUsersByFriends(int n) {
        if (n <= 0) {
            throw new IllegalArgumentException("Valoarea N trebuie să fie mai mare decât 0!");
        }

        Map<Long, Set<Long>> adjacency = buildAdjacencyMap();

        Comparator<UserStat> comparator = Comparator
                .comparingLong(UserStat::nrPrieteni).reversed()
                .thenComparing(stat -> stat.user().getLastName() != null ? stat.user().getLastName() : "",
                        String.CASE_INSENSITIVE_ORDER)
                .thenComparing(stat -> stat.user().getFirstName() != null ? stat.user().getFirstName() : "",
                        String.CASE_INSENSITIVE_ORDER)
                .thenComparing(stat -> stat.user().getId(), Comparator.nullsLast(Long::compareTo));

        return StreamSupport.stream(userRepo.findAll().spliterator(), false)
                .filter(u -> u.getId() != null)
                .map(u -> new UserStat(u, adjacency.getOrDefault(u.getId(), Collections.emptySet()).size()))
                .sorted(comparator)
                .limit(n)
                .collect(Collectors.toList());
    }

    /**
     * Generates friend suggestions (R3) for the given user, returning friends of friends who are not
     * already friends with the user, ordered descending by the number of mutual friends.
     *
     * @param userId the ID of the user for whom suggestions are generated
     * @return list of {@link FriendSuggestion} records ordered by mutual friends count descending
     * @throws IllegalArgumentException if {@code userId} is {@code null} or does not exist
     */
    public List<FriendSuggestion> getFriendSuggestions(Long userId) {
        if (userId == null) {
            throw new IllegalArgumentException("User ID cannot be null!");
        }

        Map<Long, Utilizator> usersById = loadUsersById();
        if (!usersById.containsKey(userId)) {
            throw new IllegalArgumentException("Utilizatorul cu ID " + userId + " nu există!");
        }

        Map<Long, Set<Long>> adjacency = buildAdjacencyMap();
        Set<Long> directFriends = adjacency.getOrDefault(userId, Collections.emptySet());

        Map<Long, Long> mutualFriendCounts = directFriends.stream()
                .flatMap(friendId -> adjacency.getOrDefault(friendId, Collections.emptySet()).stream())
                .filter(candidateId -> !userId.equals(candidateId))
                .filter(candidateId -> !directFriends.contains(candidateId))
                .filter(usersById::containsKey)
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));

        Comparator<FriendSuggestion> comparator = Comparator
                .comparingLong(FriendSuggestion::nrPrieteniComuni).reversed()
                .thenComparing(s -> s.user().getLastName() != null ? s.user().getLastName() : "",
                        String.CASE_INSENSITIVE_ORDER)
                .thenComparing(s -> s.user().getFirstName() != null ? s.user().getFirstName() : "",
                        String.CASE_INSENSITIVE_ORDER)
                .thenComparing(s -> s.user().getId(), Comparator.nullsLast(Long::compareTo));

        return mutualFriendCounts.entrySet().stream()
                .map(entry -> new FriendSuggestion(usersById.get(entry.getKey()), entry.getValue()))
                .sorted(comparator)
                .collect(Collectors.toList());
    }

    /**
     * Generates network-wide statistics (R4) containing the number of friend requests per status
     * and the number of new friendships per month.
     *
     * @return aggregated {@link StatisticsReport} across the entire network
     */
    public StatisticsReport getStatistics() {
        return computeStatistics(null);
    }

    /**
     * Generates user-scoped statistics (R4) containing the number of sent/received friend requests per status
     * and the number of new friendships involving the specified user per month.
     *
     * @param userId the ID of the user whose statistics are computed
     * @return aggregated {@link StatisticsReport} for the specified user
     * @throws IllegalArgumentException if {@code userId} is {@code null} or does not exist
     */
    public StatisticsReport getStatisticsForUser(Long userId) {
        if (userId == null) {
            throw new IllegalArgumentException("User ID cannot be null!");
        }
        userRepo.findOne(userId)
                .orElseThrow(() -> new IllegalArgumentException("Utilizatorul cu ID " + userId + " nu există!"));
        return computeStatistics(userId);
    }

    /**
     * Computes the statistics report either globally ({@code userId == null}) or filtered for a specific user.
     *
     * @param userId optional user ID filter
     * @return aggregated {@link StatisticsReport}
     */
    private StatisticsReport computeStatistics(Long userId) {
        Map<FriendRequestStatus, Long> countsByStatus = StreamSupport.stream(requestRepo.findAll().spliterator(), false)
                .filter(r -> userId == null || userId.equals(r.getFrom()) || userId.equals(r.getTo()))
                .filter(r -> r.getStatus() != null)
                .collect(Collectors.groupingBy(CererePrietenie::getStatus, Collectors.counting()));

        List<RequestStatusStat> requestStats = Arrays.stream(FriendRequestStatus.values())
                .map(status -> new RequestStatusStat(status, countsByStatus.getOrDefault(status, 0L)))
                .collect(Collectors.toList());

        List<MonthlyFriendshipStat> monthlyFriendships = StreamSupport.stream(friendshipRepo.findAll().spliterator(), false)
                .filter(f -> userId == null || userId.equals(f.getIdUser1()) || userId.equals(f.getIdUser2()))
                .filter(f -> f.getDate() != null)
                .collect(Collectors.groupingBy(f -> YearMonth.from(f.getDate()), Collectors.counting()))
                .entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> new MonthlyFriendshipStat(entry.getKey(), entry.getValue()))
                .collect(Collectors.toList());

        return new StatisticsReport(requestStats, monthlyFriendships);
    }

    /**
     * Loads all users once and indexes them by their identifier.
     *
     * @return map from user ID to {@link Utilizator}
     */
    private Map<Long, Utilizator> loadUsersById() {
        return StreamSupport.stream(userRepo.findAll().spliterator(), false)
                .filter(u -> u.getId() != null)
                .collect(Collectors.toMap(Utilizator::getId, Function.identity(), (first, second) -> first));
    }

    /**
     * Loads all friendships once and groups them into an undirected adjacency map ({@code userId -> friendIds})
     * using {@link Collectors#groupingBy}.
     *
     * @return map from each user ID to the set of their direct friend IDs
     */
    private Map<Long, Set<Long>> buildAdjacencyMap() {
        return StreamSupport.stream(friendshipRepo.findAll().spliterator(), false)
                .filter(f -> f.getIdUser1() != null && f.getIdUser2() != null)
                .flatMap(f -> Stream.of(
                        Map.entry(f.getIdUser1(), f.getIdUser2()),
                        Map.entry(f.getIdUser2(), f.getIdUser1())
                ))
                .collect(Collectors.groupingBy(
                        Map.Entry::getKey,
                        Collectors.mapping(Map.Entry::getValue, Collectors.toSet())
                ));
    }
}
