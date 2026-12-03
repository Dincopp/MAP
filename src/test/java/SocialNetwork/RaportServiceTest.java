package SocialNetwork;

import SocialNetwork.domain.CererePrietenie;
import SocialNetwork.domain.FriendRequestStatus;
import SocialNetwork.domain.Friendship;
import SocialNetwork.domain.Tuple;
import SocialNetwork.domain.Utilizator;
import SocialNetwork.repository.Repository;
import SocialNetwork.service.RaportService;
import SocialNetwork.service.RaportService.ActivityRecord;
import SocialNetwork.service.RaportService.ActivityType;
import SocialNetwork.service.RaportService.FriendSuggestion;
import SocialNetwork.service.RaportService.MonthlyFriendshipStat;
import SocialNetwork.service.RaportService.RequestStatusStat;
import SocialNetwork.service.RaportService.StatisticsReport;
import SocialNetwork.service.RaportService.UserStat;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link RaportService} covering reports R1–R4 and edge cases
 * using Mockito-mocked repositories.
 */
@ExtendWith(MockitoExtension.class)
public class RaportServiceTest {

    @Mock
    private Repository<Long, Utilizator> userRepo;

    @Mock
    private Repository<Tuple<Long, Long>, Friendship> friendshipRepo;

    @Mock
    private Repository<Long, CererePrietenie> requestRepo;

    private RaportService raportService;

    private Utilizator u1;
    private Utilizator u2;
    private Utilizator u3;
    private Utilizator u4;
    private Utilizator u5;

    @BeforeEach
    void setUp() {
        raportService = new RaportService(userRepo, friendshipRepo, requestRepo);

        u1 = createUser(1L, "Ana", "Popescu");
        u2 = createUser(2L, "Bogdan", "Ionescu");
        u3 = createUser(3L, "Carla", "Dumitrescu");
        u4 = createUser(4L, "Dan", "Albu");
        u5 = createUser(5L, "Elena", "Stan");
    }

    private Utilizator createUser(Long id, String firstName, String lastName) {
        Utilizator u = new Utilizator(firstName, lastName);
        u.setId(id);
        return u;
    }

    @Test
    void testR1ActivityHistorySortedChronologicallyAndValidation() {
        when(userRepo.findAll()).thenReturn(List.of(u1, u2, u3));

        Friendship f1 = new Friendship(1L, 2L, LocalDateTime.of(2026, 10, 5, 14, 0));
        Friendship fOutOfRange = new Friendship(1L, 3L, LocalDateTime.of(2026, 9, 1, 10, 0));
        when(friendshipRepo.findAll()).thenReturn(List.of(f1, fOutOfRange));

        CererePrietenie sent = new CererePrietenie(1L, 3L, FriendRequestStatus.PENDING,
                LocalDateTime.of(2026, 10, 10, 9, 30));
        sent.setId(1L);
        CererePrietenie received = new CererePrietenie(2L, 1L, FriendRequestStatus.APPROVED,
                LocalDateTime.of(2026, 10, 2, 18, 15));
        received.setId(2L);
        CererePrietenie unrelated = new CererePrietenie(2L, 3L, FriendRequestStatus.REJECTED,
                LocalDateTime.of(2026, 10, 6, 12, 0));
        unrelated.setId(3L);
        when(requestRepo.findAll()).thenReturn(List.of(sent, received, unrelated));

        List<ActivityRecord> history = raportService.getActivityHistory(
                1L,
                LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 10, 31)
        );

        assertEquals(3, history.size());
        assertEquals(ActivityType.REQUEST_RECEIVED, history.get(0).type());
        assertEquals("APPROVED", history.get(0).status());
        assertEquals(ActivityType.FRIENDSHIP_CREATED, history.get(1).type());
        assertEquals(u2, history.get(1).otherUser());
        assertEquals(ActivityType.REQUEST_SENT, history.get(2).type());
        assertEquals("PENDING", history.get(2).status());

        // Empty period
        List<ActivityRecord> emptyHistory = raportService.getActivityHistory(
                1L,
                LocalDate.of(2025, 1, 1),
                LocalDate.of(2025, 1, 31)
        );
        assertTrue(emptyHistory.isEmpty());

        // Invalid periods
        assertThrows(IllegalArgumentException.class, () ->
                raportService.getActivityHistory(1L, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 10, 1)));
        assertThrows(IllegalArgumentException.class, () ->
                raportService.getActivityHistory(1L, null, LocalDate.of(2026, 10, 1)));
    }

    @Test
    void testR2TopNUsersSortedByFriendsDescThenNameAsc() {
        when(userRepo.findAll()).thenReturn(List.of(u1, u2, u3, u4, u5));
        // u1 has 2 friends (u2, u3); u2 has 2 friends (u1, u4); u3 has 1; u4 has 1; u5 has 0
        when(friendshipRepo.findAll()).thenReturn(List.of(
                new Friendship(1L, 2L, LocalDateTime.now()),
                new Friendship(1L, 3L, LocalDateTime.now()),
                new Friendship(2L, 4L, LocalDateTime.now())
        ));

        List<UserStat> top3 = raportService.getTopUsersByFriends(3);

        assertEquals(3, top3.size());
        // Tie between u1 (Popescu) and u2 (Ionescu) with 2 friends -> Ionescu comes first
        assertEquals(u2, top3.get(0).user());
        assertEquals(2L, top3.get(0).nrPrieteni());
        assertEquals(u1, top3.get(1).user());
        assertEquals(2L, top3.get(1).nrPrieteni());
        // Tie between u3 (Dumitrescu) and u4 (Albu) with 1 friend -> Albu comes first
        assertEquals(u4, top3.get(2).user());
        assertEquals(1L, top3.get(2).nrPrieteni());

        verify(friendshipRepo, times(1)).findAll();
        assertThrows(IllegalArgumentException.class, () -> raportService.getTopUsersByFriends(0));
    }

    @Test
    void testR3FriendSuggestionsRankedByMutualFriends() {
        when(userRepo.findAll()).thenReturn(List.of(u1, u2, u3, u4, u5));
        // u1 friends: u2, u3
        // u2 friends: u1, u4, u5
        // u3 friends: u1, u4
        // => Suggestions for u1: u4 (2 mutual friends: u2, u3), u5 (1 mutual friend: u2)
        when(friendshipRepo.findAll()).thenReturn(List.of(
                new Friendship(1L, 2L, LocalDateTime.now()),
                new Friendship(1L, 3L, LocalDateTime.now()),
                new Friendship(2L, 4L, LocalDateTime.now()),
                new Friendship(3L, 4L, LocalDateTime.now()),
                new Friendship(2L, 5L, LocalDateTime.now())
        ));

        List<FriendSuggestion> suggestions = raportService.getFriendSuggestions(1L);

        assertEquals(2, suggestions.size());
        assertEquals(u4, suggestions.get(0).user());
        assertEquals(2L, suggestions.get(0).nrPrieteniComuni());
        assertEquals(u5, suggestions.get(1).user());
        assertEquals(1L, suggestions.get(1).nrPrieteniComuni());
        verify(friendshipRepo, times(1)).findAll();
    }

    @Test
    void testR3FriendSuggestionsEmptyForUserWithoutFriends() {
        when(userRepo.findAll()).thenReturn(List.of(u1, u2, u5));
        when(friendshipRepo.findAll()).thenReturn(List.of(
                new Friendship(1L, 2L, LocalDateTime.now())
        ));

        List<FriendSuggestion> suggestions = raportService.getFriendSuggestions(5L);
        assertTrue(suggestions.isEmpty());
    }

    @Test
    void testR4StatisticsGlobalAndUserScoped() {
        CererePrietenie r1 = new CererePrietenie(1L, 2L, FriendRequestStatus.PENDING,
                LocalDateTime.of(2026, 10, 1, 10, 0));
        CererePrietenie r2 = new CererePrietenie(2L, 3L, FriendRequestStatus.APPROVED,
                LocalDateTime.of(2026, 10, 2, 10, 0));
        CererePrietenie r3 = new CererePrietenie(3L, 1L, FriendRequestStatus.REJECTED,
                LocalDateTime.of(2026, 11, 3, 10, 0));
        CererePrietenie r4 = new CererePrietenie(4L, 5L, FriendRequestStatus.PENDING,
                LocalDateTime.of(2026, 11, 4, 10, 0));
        when(requestRepo.findAll()).thenReturn(List.of(r1, r2, r3, r4));

        when(friendshipRepo.findAll()).thenReturn(List.of(
                new Friendship(1L, 2L, LocalDateTime.of(2026, 10, 5, 12, 0)),
                new Friendship(2L, 3L, LocalDateTime.of(2026, 10, 15, 12, 0)),
                new Friendship(1L, 4L, LocalDateTime.of(2026, 11, 1, 12, 0))
        ));

        StatisticsReport globalReport = raportService.getStatistics();
        assertEquals(
                List.of(
                        new RequestStatusStat(FriendRequestStatus.PENDING, 2),
                        new RequestStatusStat(FriendRequestStatus.APPROVED, 1),
                        new RequestStatusStat(FriendRequestStatus.REJECTED, 1)
                ),
                globalReport.requestStats()
        );
        assertEquals(
                List.of(
                        new MonthlyFriendshipStat(YearMonth.of(2026, 10), 2),
                        new MonthlyFriendshipStat(YearMonth.of(2026, 11), 1)
                ),
                globalReport.monthlyFriendships()
        );

        when(userRepo.findOne(1L)).thenReturn(Optional.of(u1));
        StatisticsReport user1Report = raportService.getStatisticsForUser(1L);
        assertEquals(
                List.of(
                        new RequestStatusStat(FriendRequestStatus.PENDING, 1),
                        new RequestStatusStat(FriendRequestStatus.APPROVED, 0),
                        new RequestStatusStat(FriendRequestStatus.REJECTED, 1)
                ),
                user1Report.requestStats()
        );
        assertEquals(
                List.of(
                        new MonthlyFriendshipStat(YearMonth.of(2026, 10), 1),
                        new MonthlyFriendshipStat(YearMonth.of(2026, 11), 1)
                ),
                user1Report.monthlyFriendships()
        );
    }
}
