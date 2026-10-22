package com.ing2.dining.philosopher.token;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.ing2.dining.common.clock.LamportClock;
import com.ing2.dining.common.domain.EventType;
import com.ing2.dining.common.domain.PhilosopherEvent;
import com.ing2.dining.common.protocol.ForkRequestQueue;
import com.ing2.dining.common.protocol.ForkToken;
import com.ing2.dining.common.protocol.TokenRequest;
import com.ing2.dining.common.protocol.TokenTransfer;
import com.ing2.dining.common.util.Ids;
import com.ing2.dining.philosopher.config.PhilosopherProperties;
import com.ing2.dining.philosopher.event.EventPublisher;

/**
 * Protocole d'exclusion mutuelle distribue par jetons (section 3.3).
 *
 * <h2>Principes</h2>
 * <ul>
 *   <li>Chaque philosophe Pi possede la fourchette Fi et son jeton unique. Il n'existe
 *       aucun service central de fourchettes.</li>
 *   <li>Un philosophe qui veut manger diffuse une demande horodatee (Lamport) a tous ses
 *       pairs. Chaque destinataire memorise la demande dans une file ordonnee par
 *       {@code (horodatage logique, identifiant)}.</li>
 *   <li>Un jeton n'est jamais duplique : il est soit chez son proprietaire, soit chez un
 *       seul emprunteur. Le transfert est idempotent (identifiant de transfert).</li>
 *   <li>Le detenteur d'un jeton le cede a la plus ancienne demande en attente des qu'il
 *       ne l'utilise pas. S'il mange, il differe le transfert.</li>
 * </ul>
 *
 * <h2>Evitement de l'interblocage</h2>
 * <p>Un philosophe peut detenir un jeton et attendre le second (attente circulaire
 * possible). La regle de preemption levee ci-dessous la brise : si un philosophe
 * possede un jeton mais n'a pas encore commence a manger, et qu'une demande
 * <em>plus ancienne</em> concerne ce jeton, il le cede immediatement et poursuit son
 * attente. L'ordre total logique etant acyclique, le plus ancien demandeur finit
 * toujours par obtenir les deux jetons : pas d'interblocage.
 *
 * <h2>Equite</h2>
 * <p>Une demande conserve son horodatage d'origine lors des retransmissions : sa
 * priorite ne se degrade donc pas avec le temps. Les jetons sont servis dans l'ordre
 * FIFO logique, ce qui borne l'attente (pas de famine) tant que les messages finissent
 * par etre delivres.
 *
 * <h2>Surete en concurrence</h2>
 * <p>Les transitions d'une fourchette (verification de detention, retrait de la file,
 * marquage du jeton comme envoye, creation du transfert) sont atomiques grace a un
 * verrou par fourchette. Les appels reseau sont effectues <em>hors</em> de ce verrou :
 * aucun cycle d'attente entre deux philosophes ne peut naitre des verrous locaux, et
 * deux threads ne peuvent pas transferer le meme jeton.
 *
 * <h2>Tolerance aux pannes</h2>
 * <p>Les envois HTTP sont retentes ; une demande non satisfaite dans le delai
 * {@code token-timeout-ms} est retransmise avec le meme horodatage, jusqu'a
 * {@code token-max-attempts}. Les jetons deja obtenus sont alors restitues pour ne pas
 * bloquer les autres philosophes. Si un transfert reste incertain apres retentatives,
 * le jeton n'est jamais restaure localement (surete : pas de duplication du droit),
 * ce qui peut rendre une fourchette indisponible : cette limite est documentee.
 */
@Component
public class TokenProtocol {

    private static final Logger log = LoggerFactory.getLogger(TokenProtocol.class);

    private final PhilosopherProperties properties;
    private final PeerClient peerClient;
    private final EventPublisher eventPublisher;
    private final LamportClock clock;

    private final int ownedForkId;
    private final ForkToken ownedToken;
    private final Map<Integer, ForkRequestQueue> queues = new ConcurrentHashMap<>();
    private final Map<Integer, Object> forkLocks = new ConcurrentHashMap<>();
    private final Set<Integer> borrowedTokens = ConcurrentHashMap.newKeySet();
    private final Set<String> seenRequestIds = ConcurrentHashMap.newKeySet();
    private final Set<String> seenTransferIds = ConcurrentHashMap.newKeySet();

    private final Object mealMonitor = new Object();

    private volatile TokenRequest myRequest;
    private volatile List<Integer> wantedForks = List.of();
    private volatile boolean eating;

    public TokenProtocol(PhilosopherProperties properties,
                         PeerClient peerClient,
                         EventPublisher eventPublisher,
                         LamportClock clock) {
        this.properties = properties;
        this.peerClient = peerClient;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.ownedForkId = properties.ownedForkId();
        this.ownedToken = new ForkToken(ownedForkId, properties.id());
    }

    // ------------------------------------------------------------------ Acquisition / liberation

    /**
     * Tente d'obtenir les deux jetons. Bloque jusqu'a succes ou epuisement des tentatives.
     *
     * @param forks fourchettes souhaitees (deux en pratique)
     * @return vrai si les deux jetons sont detenus, faux sinon
     */
    public boolean acquire(List<Integer> forks) {
        this.wantedForks = List.copyOf(forks);

        // La demande est creee une seule fois : les retransmissions conservent
        // l'horodatage initial, donc la priorite acquise (equite).
        TokenRequest request = new TokenRequest(
                Ids.newId("req"), properties.id(), clock.tick(), forks, Instant.now(), 1);

        for (int attempt = 1; attempt <= properties.tokenMaxAttempts(); attempt++) {
            synchronized (mealMonitor) {
                this.myRequest = request;
            }
            emit(EventType.REQUEST_SENT, forks,
                    "demande " + request.requestId() + " L" + request.lamportClock() + " tentative " + attempt);

            peerClient.broadcastRequest(properties.peers().keySet(), request.withAttempt(attempt));

            if (awaitTokens(forks, properties.tokenTimeoutMs())) {
                return true;
            }

            synchronized (mealMonitor) {
                this.myRequest = null;
            }
            releaseBorrowedTokens("timeout, restitution des jetons deja obtenus");
            emit(EventType.ERROR, forks, "jetons non obtenus dans le delai (tentative " + attempt + ")");
        }

        wantedForks = List.of();
        return false;
    }

    /** Libere les jetons detenus a la fin du repas. */
    public void release() {
        eating = false;
        synchronized (mealMonitor) {
            myRequest = null;
        }
        releaseBorrowedTokens("fin de repas");
        wantedForks = List.of();
        // Le jeton possede localement peut maintenant etre cede a une demande en attente.
        dispatch(ownedForkId);
    }

    // ------------------------------------------------------------------ Reception des messages

    /**
     * Reception d'une demande diffusee par un pair.
     *
     * @return vrai si la demande est nouvelle, faux si c'est une retransmission connue
     */
    public boolean receiveRequest(TokenRequest request) {
        if (properties.id().equals(request.requesterId())) {
            return false;
        }
        clock.update(request.lamportClock());

        // Une retransmission porte le meme identifiant : elle ne doit pas produire un
        // second evenement, mais elle doit etre reinseree dans les files car la demande
        // a pu etre servie puis perdue. Les files dedupliquent par identifiant.
        boolean isNew = remember(seenRequestIds, request.requestId());
        if (isNew) {
            emit(EventType.REQUEST_RECEIVED, request.forkIds(),
                    "de " + request.requesterId() + " L" + request.lamportClock());
        }

        for (Integer forkId : request.forkIds()) {
            if (isRelevant(forkId)) {
                queues.computeIfAbsent(forkId, ForkRequestQueue::new).enqueue(request);
                dispatch(forkId);
            }
        }
        return isNew;
    }

    /**
     * Reception d'un jeton.
     *
     * @return vrai si le transfert est valide (ou deja traite), faux s'il est mal adresse
     */
    public boolean receiveTransfer(TokenTransfer transfer) {
        if (!properties.id().equals(transfer.toId())) {
            log.warn("Jeton {} recu par erreur : destinataire {} mais je suis {}",
                    transfer.forkId(), transfer.toId(), properties.id());
            return false;
        }
        clock.update(transfer.lamportClock());

        if (!remember(seenTransferIds, transfer.transferId())) {
            return true;
        }

        int forkId = transfer.forkId();

        if (forkId == ownedForkId) {
            // Retour d'un jeton prete : il redevient disponible chez son proprietaire.
            synchronized (lockFor(forkId)) {
                ownedToken.receive(transfer.fromId());
            }
            emit(EventType.TOKEN_RECEIVED, List.of(forkId), "retour de " + transfer.fromId());
            dispatch(forkId);
            synchronized (mealMonitor) {
                mealMonitor.notifyAll();
            }
            return true;
        }

        boolean wanted = wantedForks.contains(forkId);
        if (!wanted) {
            emit(EventType.TOKEN_RECEIVED, List.of(forkId),
                    "jeton non desire, renvoi immediat au proprietaire");
            returnToOwner(forkId);
            return true;
        }

        boolean added;
        synchronized (lockFor(forkId)) {
            added = borrowedTokens.add(forkId);
        }
        if (added) {
            emit(EventType.TOKEN_RECEIVED, List.of(forkId), "de " + transfer.fromId());
            synchronized (mealMonitor) {
                mealMonitor.notifyAll();
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ Etat

    public boolean ownsFork(int forkId) {
        return forkId == ownedForkId;
    }

    public boolean hasToken(int forkId) {
        return forkId == ownedForkId ? ownedToken.isTokenPresent() : borrowedTokens.contains(forkId);
    }

    public boolean isEating() {
        return eating;
    }

    public int ownedForkId() {
        return ownedForkId;
    }

    public TokenStateView view() {
        Map<Integer, List<TokenRequest>> pending = new LinkedHashMap<>();
        queues.forEach((fork, queue) -> pending.put(fork, queue.pending()));
        return new TokenStateView(
                properties.id(),
                ownedForkId,
                ownedToken.isTokenPresent(),
                ownedToken.tokenHolderId(),
                List.copyOf(borrowedTokens),
                wantedForks,
                eating,
                myRequest == null ? null : myRequest.requestId(),
                pending);
    }

    /** Remet le protocole a zero (tests, demonstrations). */
    public void reset() {
        eating = false;
        myRequest = null;
        wantedForks = List.of();
        borrowedTokens.clear();
        queues.clear();
        forkLocks.clear();
        seenRequestIds.clear();
        seenTransferIds.clear();
    }

    // ------------------------------------------------------------------ Interne

    private Object lockFor(int forkId) {
        return forkLocks.computeIfAbsent(forkId, id -> new Object());
    }

    private boolean awaitTokens(List<Integer> forks, long timeoutMs) {
        long deadline = System.nanoTime() + timeoutMs * 1_000_000L;
        synchronized (mealMonitor) {
            while (!allTokensHeld(forks)) {
                long remainingMs = (deadline - System.nanoTime()) / 1_000_000L;
                if (remainingMs <= 0) {
                    return allTokensHeld(forks);
                }
                try {
                    mealMonitor.wait(remainingMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
            // Engagement atomique : une fois "eating" vrai sous mealMonitor, dispatch()
            // ne peut plus retirer un jeton dont ce philosophe a besoin. Sans cela, un
            // jeton pouvait etre preempte entre la verification et le debut du repas,
            // ce qui autorisait deux philosophes a utiliser la meme fourchette.
            eating = true;
            return true;
        }
    }

    private boolean allTokensHeld(List<Integer> forks) {
        for (Integer fork : forks) {
            if (!hasToken(fork)) {
                return false;
            }
        }
        return true;
    }

    private boolean isRelevant(int forkId) {
        return ownsFork(forkId) || borrowedTokens.contains(forkId);
    }

    /**
     * Cede le jeton d'une fourchette a la plus ancienne demande en attente, si le
     * detenteur ne l'utilise pas (ou si la demande est prioritaire sur la sienne).
     *
     * <p>La decision et le marquage du jeton sont atomiques ; l'envoi reseau est
     * effectue apres relachement du verrou de fourchette.
     */
    private void dispatch(int forkId) {
        String receiverId;
        TokenTransfer transfer;
        String preemptedFrom = null;

        synchronized (lockFor(forkId)) {
            if (!hasToken(forkId)) {
                return;
            }
            ForkRequestQueue queue = queues.get(forkId);
            if (queue == null) {
                return;
            }
            TokenRequest next = queue.peek().orElse(null);
            if (next == null) {
                return;
            }
            if (next.requesterId().equals(properties.id())) {
                queue.poll();
                return;
            }

            // La decision d'utiliser ou de ceder le jeton est prise sous mealMonitor,
            // le meme verrou que l'engagement "eating" de awaitTokens(). Cela exclut
            // la fenetre ou un philosophe venait d'obtenir ses deux jetons sans avoir
            // encore marque son repas comme commence.
            synchronized (mealMonitor) {
                if (wantedForks.contains(forkId)) {
                    if (eating) {
                        return;
                    }
                    if (myRequest != null) {
                        // Preemption : je ne garde le jeton que si ma demande est prioritaire.
                        if (TokenRequest.TOTAL_ORDER.compare(myRequest, next) <= 0) {
                            return;
                        }
                        preemptedFrom = next.requesterId();
                    }
                }

                queue.poll();
                receiverId = next.requesterId();
                transfer = new TokenTransfer(
                        Ids.newId("tok"), forkId, properties.id(), receiverId, clock.tick(), Instant.now());

                if (forkId == ownedForkId) {
                    ownedToken.send(receiverId);
                } else {
                    borrowedTokens.remove(forkId);
                }
            }
        }

        if (preemptedFrom != null) {
            emit(EventType.TOKEN_SENT, List.of(forkId),
                    "preemption par la demande plus ancienne de " + preemptedFrom);
        }

        boolean sent = peerClient.sendTransfer(receiverId, transfer);
        if (sent) {
            emit(EventType.TOKEN_SENT, List.of(forkId), "vers " + receiverId);
        } else {
            // Le destinataire a pu recevoir le jeton malgre la perte de la reponse :
            // on ne le restaure pas localement pour ne jamais dupliquer le droit.
            emit(EventType.ERROR, List.of(forkId),
                    "transfert incertain vers " + receiverId + " : jeton gele par surete");
        }
    }

    private void releaseBorrowedTokens(String reason) {
        List<Integer> held = new ArrayList<>(borrowedTokens);
        for (Integer forkId : held) {
            boolean removed;
            synchronized (lockFor(forkId)) {
                removed = borrowedTokens.remove(forkId);
            }
            if (removed) {
                emit(EventType.TOKEN_SENT, List.of(forkId), "restitution (" + reason + ")");
                returnToOwner(forkId);
            }
        }
    }

    private void returnToOwner(int forkId) {
        String ownerId = PhilosopherProperties.ownerOf(forkId);
        if (ownerId.equals(properties.id())) {
            synchronized (lockFor(forkId)) {
                ownedToken.receive(properties.id());
            }
            dispatch(forkId);
            return;
        }
        TokenTransfer transfer = new TokenTransfer(
                Ids.newId("tok"), forkId, properties.id(), ownerId, clock.tick(), Instant.now());
        if (peerClient.sendTransfer(ownerId, transfer)) {
            emit(EventType.TOKEN_SENT, List.of(forkId), "retour au proprietaire " + ownerId);
        } else {
            emit(EventType.ERROR, List.of(forkId),
                    "restitution incertaine a " + ownerId + " : jeton gele par surete");
        }
    }

    private boolean remember(Set<String> seen, String id) {
        boolean added = seen.add(id);
        if (seen.size() > 20_000) {
            seen.clear();
            seen.add(id);
        }
        return added;
    }

    private void emit(EventType type, List<Integer> forks, String details) {
        eventPublisher.publish(new PhilosopherEvent(
                Ids.newId("evt"), properties.id(), type, clock.tick(), Instant.now(), forks, details));
    }
}
