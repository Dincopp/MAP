package SocialNetwork;

import SocialNetwork.domain.CererePrietenie;
import SocialNetwork.domain.FriendRequestStatus;
import SocialNetwork.domain.Friendship;
import SocialNetwork.domain.Tuple;
import SocialNetwork.domain.Utilizator;
import SocialNetwork.repository.Repository;
import SocialNetwork.service.CererePrietenieService;
import SocialNetwork.service.NetworkService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link CererePrietenieService} using Mockito mocks for all repositories
 * so no database connection is used.
 */
@ExtendWith(MockitoExtension.class)
public class CererePrietenieServiceMockitoTest {

    @Mock
    private Repository<Long, CererePrietenie> requestRepo;

    @Mock
    private Repository<Long, Utilizator> userRepo;

    @Mock
    private Repository<Tuple<Long, Long>, Friendship> friendshipRepo;

    private NetworkService networkService;
    private CererePrietenieService cerereService;

    private Utilizator user1;
    private Utilizator user2;
    private Utilizator user3;

    @BeforeEach
    void setUp() {
        networkService = new NetworkService(userRepo, friendshipRepo);
        cerereService = new CererePrietenieService(requestRepo, userRepo, networkService);

        user1 = new Utilizator("Ana", "Popescu");
        user1.setId(1L);
        user2 = new Utilizator("Ion", "Ionescu");
        user2.setId(2L);
        user3 = new Utilizator("Maria", "Radu");
        user3.setId(3L);
    }

    @Test
    void testSendRequestToSelfThrowsException() {
        assertThrows(IllegalArgumentException.class, () -> cerereService.sendRequest(1L, 1L));

        verify(requestRepo, never()).save(any());
        verifyNoInteractions(userRepo, friendshipRepo);
    }

    @Test
    void testSendDuplicatePendingRequestThrowsException() {
        CererePrietenie existingPending = new CererePrietenie(
                1L, 2L, FriendRequestStatus.PENDING, LocalDateTime.now()
        );
        existingPending.setId(100L);

        when(userRepo.findOne(1L)).thenReturn(Optional.of(user1));
        when(userRepo.findOne(2L)).thenReturn(Optional.of(user2));
        when(friendshipRepo.findOne(new Tuple<>(1L, 2L))).thenReturn(Optional.empty());
        when(requestRepo.findAll()).thenReturn(List.of(existingPending));

        assertThrows(IllegalArgumentException.class, () -> cerereService.sendRequest(1L, 2L));
        assertThrows(IllegalArgumentException.class, () -> cerereService.sendRequest(2L, 1L));

        verify(requestRepo, never()).save(any());
    }

    @Test
    void testAcceptRequestSetsStatusApprovedAndSavesFriendship() {
        CererePrietenie pending = new CererePrietenie(
                1L, 2L, FriendRequestStatus.PENDING, LocalDateTime.now()
        );
        pending.setId(10L);

        when(requestRepo.findOne(10L)).thenReturn(Optional.of(pending));
        when(requestRepo.update(any(CererePrietenie.class))).thenReturn(Optional.empty());
        when(userRepo.findOne(1L)).thenReturn(Optional.of(user1));
        when(userRepo.findOne(2L)).thenReturn(Optional.of(user2));
        when(friendshipRepo.save(any(Friendship.class))).thenReturn(Optional.empty());

        CererePrietenie result = cerereService.acceptRequest(10L, 2L);

        assertEquals(FriendRequestStatus.APPROVED, result.getStatus());
        verify(requestRepo).update(argThat(req ->
                req.getId().equals(10L) && req.getStatus() == FriendRequestStatus.APPROVED
        ));
        verify(friendshipRepo).save(argThat(friendship ->
                friendship.getIdUser1().equals(1L) && friendship.getIdUser2().equals(2L)
        ));
    }

    @Test
    void testRejectRequestSetsStatusRejectedAndDoesNotSaveFriendship() {
        CererePrietenie pending = new CererePrietenie(
                1L, 2L, FriendRequestStatus.PENDING, LocalDateTime.now()
        );
        pending.setId(11L);

        when(requestRepo.findOne(11L)).thenReturn(Optional.of(pending));
        when(requestRepo.update(any(CererePrietenie.class))).thenReturn(Optional.empty());

        CererePrietenie result = cerereService.rejectRequest(11L, 2L);

        assertEquals(FriendRequestStatus.REJECTED, result.getStatus());
        verify(requestRepo).update(argThat(req ->
                req.getId().equals(11L) && req.getStatus() == FriendRequestStatus.REJECTED
        ));
        verify(friendshipRepo, never()).save(any());
    }

    @Test
    void testSendValidRequestSavesPendingRequest() {
        when(userRepo.findOne(1L)).thenReturn(Optional.of(user1));
        when(userRepo.findOne(2L)).thenReturn(Optional.of(user2));
        when(friendshipRepo.findOne(new Tuple<>(1L, 2L))).thenReturn(Optional.empty());
        when(requestRepo.findAll()).thenReturn(List.of());
        when(requestRepo.save(any(CererePrietenie.class))).thenReturn(Optional.empty());

        CererePrietenie created = cerereService.sendRequest(1L, 2L);

        assertNotNull(created.getId());
        assertEquals(FriendRequestStatus.PENDING, created.getStatus());
        assertEquals(1L, created.getFrom());
        assertEquals(2L, created.getTo());
        verify(requestRepo).save(any(CererePrietenie.class));
    }

    @Test
    void testNonRecipientCannotRespondToRequest() {
        CererePrietenie pending = new CererePrietenie(
                1L, 2L, FriendRequestStatus.PENDING, LocalDateTime.now()
        );
        pending.setId(12L);

        when(requestRepo.findOne(12L)).thenReturn(Optional.of(pending));

        assertThrows(IllegalArgumentException.class, () -> cerereService.acceptRequest(12L, 3L));
        verify(requestRepo, never()).update(any());
        verify(friendshipRepo, never()).save(any());
    }
}
