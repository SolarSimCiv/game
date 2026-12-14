package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable NAG account and invite data received from the documented Accounts API. */
public final class NagSocial {
    public static final class Profile {
        public final String id, username, avatarUrl;
        public Profile(String id, String username, String avatarUrl) {
            this.id = id == null ? "" : id;
            this.username = username == null ? "" : username;
            this.avatarUrl = avatarUrl == null ? "" : avatarUrl;
        }
        public boolean signedIn() { return !id.isEmpty(); }
    }
    public static final class Relationship {
        public final SocialFriend friend;
        public final String status;
        public Relationship(SocialFriend friend, String status) {
            this.friend = friend;
            this.status = status;
        }
    }
    public static final class Invitation {
        public final String id, kind, status, senderId, recipientId, sessionId;
        public final long expiresAt;
        public Invitation(String id, String kind, String status,
                          String senderId, String recipientId, String sessionId, long expiresAt) {
            this.id = id == null ? "" : id;
            this.kind = kind == null ? "" : kind;
            this.status = status == null ? "" : status;
            this.senderId = senderId == null ? "" : senderId;
            this.recipientId = recipientId == null ? "" : recipientId;
            this.sessionId = sessionId == null ? "" : sessionId;
            this.expiresAt = expiresAt;
        }
    }
    public static final class Snapshot {
        public final Profile profile;
        public final String status;
        public final List<Relationship> friends;
        public final List<Invitation> invites;
        public final int incoming;
        public Snapshot(Profile profile, String status,
                        List<Relationship> friends, List<Invitation> invites, int incoming) {
            this.profile = profile;
            this.status = status == null ? "" : status;
            this.friends = Collections.unmodifiableList(new ArrayList<>(friends));
            this.invites = Collections.unmodifiableList(new ArrayList<>(invites));
            this.incoming = incoming;
        }
        public static Snapshot signedOut(String reason) {
            return new Snapshot(new Profile("", "", ""), reason,
                    Collections.emptyList(), Collections.emptyList(), 0);
        }
    }
    private NagSocial() {}
}
