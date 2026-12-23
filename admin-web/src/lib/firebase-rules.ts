export const FIRESTORE_RULES_TEXT = `rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {

    function isAdmin() {
      return request.auth != null
        && request.auth.token.email_verified == true
        && (
          request.auth.token.email.lower() == 'jojo219884@gmail.com' ||
          request.auth.token.email.lower() == 'aabito986f@gmail.com' ||
          request.auth.token.email.lower() == 'chaiwala78@gmail.com' ||
          request.auth.token.email.lower() == 'chaiwala@gmail.com'
        );
    }

    match /app_config/{doc} {
      allow read: if true;
      allow write: if isAdmin();
    }

    match /configs/{doc} {
      allow read: if true;
      allow write: if isAdmin();
    }

    match /content_overrides/{id} {
      allow read: if true;
      allow write: if isAdmin();
    }

    match /broadcast_notifications/{id} {
      allow read: if true;
      allow create, update, delete: if isAdmin();
    }

    match /scheduled_notifications/{id} {
      allow read, write: if isAdmin();
    }

    match /banned_devices/{deviceId} {
      allow get: if true;
      allow list, create, update, delete: if isAdmin();
    }

    match /user_reports/{id} {
      allow read, update, delete: if isAdmin();
      allow create: if request.resource.data.keys().hasAll(['kind', 'title', 'status', 'createdAt'])
        && request.resource.data.keys().size() <= 14
        && (request.resource.data.kind == 'broken_stream' || request.resource.data.kind == 'request')
        && request.resource.data.status == 'pending'
        && request.resource.data.title is string
        && request.resource.data.title.size() >= 1
        && request.resource.data.title.size() <= 200
        && request.resource.data.createdAt is int;
    }

    match /playback_errors/{id} {
      allow read, delete: if isAdmin();
      allow create: if request.resource.data.keys().hasAll(['title', 'category', 'createdAt'])
        && request.resource.data.keys().size() <= 14
        && request.resource.data.title is string
        && request.resource.data.title.size() <= 200
        && request.resource.data.category is string
        && request.resource.data.category.size() <= 60
        && request.resource.data.createdAt is int;
    }

    match /search_events/{id} {
      allow read, delete: if isAdmin();
      allow create: if request.resource.data.keys().hasAll(['query', 'resultCount', 'createdAt'])
        && request.resource.data.keys().size() <= 10
        && request.resource.data.query is string
        && request.resource.data.query.size() >= 1
        && request.resource.data.query.size() <= 120
        && request.resource.data.resultCount is int
        && request.resource.data.createdAt is int;
    }

    match /app_devices/{deviceId} {
      allow read, delete: if isAdmin();
      allow create, update: if request.resource.data.deviceId == deviceId
        && request.resource.data.isGuest is bool
        && request.resource.data.appVersion is string
        && request.resource.data.lastActiveTimestamp is int
        && request.resource.data.keys().size() <= 14;
    }

    match /users/{uid} {
      allow read, write: if request.auth != null && (request.auth.uid == uid || isAdmin());

      match /{subcollection=**} {
        allow read, write: if request.auth != null && (request.auth.uid == uid || isAdmin());
      }
    }

    match /fcm_tokens/{token} {
      allow create, update: if request.resource.data.keys().size() <= 12;
      allow read, delete: if isAdmin();
    }

    match /{document=**} {
      allow read, write: if false;
    }
  }
}`;

export const RTDB_RULES_TEXT = `{
  "rules": {
    ".read": false,
    ".write": false,
    "app_config": {
      ".read": true,
      ".write": "auth != null && auth.token.email_verified == true && (auth.token.email == 'jojo219884@gmail.com' || auth.token.email == 'aabito986f@gmail.com' || auth.token.email == 'chaiwala78@gmail.com' || auth.token.email == 'chaiwala@gmail.com')"
    },
    "configs": {
      ".read": true,
      ".write": "auth != null && auth.token.email_verified == true && (auth.token.email == 'jojo219884@gmail.com' || auth.token.email == 'aabito986f@gmail.com' || auth.token.email == 'chaiwala78@gmail.com' || auth.token.email == 'chaiwala@gmail.com')",
      "heroCarousel": {
        ".read": true,
        ".write": "auth != null && auth.token.email_verified == true && (auth.token.email == 'jojo219884@gmail.com' || auth.token.email == 'aabito986f@gmail.com' || auth.token.email == 'chaiwala78@gmail.com' || auth.token.email == 'chaiwala@gmail.com')"
      }
    },
    "app_bans": {
      ".read": "auth != null && auth.token.email_verified == true && (auth.token.email == 'jojo219884@gmail.com' || auth.token.email == 'aabito986f@gmail.com' || auth.token.email == 'chaiwala78@gmail.com' || auth.token.email == 'chaiwala@gmail.com')",
      "$deviceId": {
        ".read": true,
        ".write": "auth != null && auth.token.email_verified == true && (auth.token.email == 'jojo219884@gmail.com' || auth.token.email == 'aabito986f@gmail.com' || auth.token.email == 'chaiwala78@gmail.com' || auth.token.email == 'chaiwala@gmail.com')"
      }
    },
    "users": {
      "$uid": {
        ".read": "auth != null && auth.uid === $uid",
        ".write": "auth != null && auth.uid === $uid"
      }
    },
    "telemetry_edge": {
      ".read": "auth != null && auth.token.email_verified == true && (auth.token.email == 'jojo219884@gmail.com' || auth.token.email == 'aabito986f@gmail.com' || auth.token.email == 'chaiwala78@gmail.com' || auth.token.email == 'chaiwala@gmail.com')",
      "devices": {
        ".indexOn": ["lastActiveTimestamp", "isGuest", "appVersion"],
        "$deviceId": {
          ".read": "auth != null && auth.token.email_verified == true && (auth.token.email == 'jojo219884@gmail.com' || auth.token.email == 'aabito986f@gmail.com' || auth.token.email == 'chaiwala78@gmail.com' || auth.token.email == 'chaiwala@gmail.com')",
          ".write": "newData.hasChildren(['deviceId', 'isGuest', 'lastActiveTimestamp']) && newData.child('deviceId').val() === $deviceId"
        }
      }
    }
  }
}`;
