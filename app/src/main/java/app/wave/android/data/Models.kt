package app.wave.android.data

import kotlinx.serialization.Serializable

@Serializable
data class Track(
    val id: String,
    val title: String = "",
    val artist_id: String = "",
    val artist_name: String = "",
    val album_id: String? = null,
    val album_title: String? = null,
    val genre: String? = null,
    val description: String = "",
    val release_date: String? = null,
    val lyrics: String = "",
    val explicit: Boolean = false,
    val artwork_url: String? = null,
    val duration_sec: Int = 0,
    val play_count: Long = 0,
    val like_count: Long = 0,
    val published_at: String? = null,
    val spotify_url: String? = null,
    val status: String? = null,
    val takedown_reason: String? = null,
    val is_owner: Boolean = false,
    val liked: Boolean = false,
    val weekly_plays: Int? = null,
    /** Local-only: content:// URI for music on this device (never sent to Wave). */
    val local_uri: String? = null,
    /** "wave" (Wave catalogue) or an outside source such as "audius". */
    val source: String = "wave",
    /** Outside sources: the audio URL to play directly (no Wave signed URL needed). */
    val direct_url: String? = null,
    /** Outside sources: the track / artist page to credit and link back to. */
    val external_url: String? = null,
    val external_artist_url: String? = null,
) {
    val isLocal get() = local_uri != null
    val isExternal get() = source != "wave"
    /** True only for Wave-catalogue tracks (likes, playlists, reports, stream URLs from the Wave backend). */
    val isWave get() = !isLocal && !isExternal
}

@Serializable
data class Artist(
    val id: String,
    val username: String = "",
    val display_name: String = "",
    val avatar_url: String? = null,
    val banner_url: String? = null,
    val bio: String = "",
    val genre: String? = null,
    val is_musician: Boolean = false,
    val follower_count: Long = 0,
    val following_count: Long = 0,
    val followed: Boolean = false,
    val is_self: Boolean = false,
    // admin-only extras
    val email: String? = null,
    val wave_role: String? = null,
    val account_status: String? = null,
    val is_owner: Boolean = false,
    val musician_suspended: Boolean = false,
)

@Serializable
data class Album(
    val id: String,
    val title: String = "",
    val type: String = "album",
    val artist_id: String = "",
    val artist_name: String = "",
    val artwork_url: String? = null,
    val description: String = "",
    val release_date: String? = null,
    val genre: String? = null,
    val track_count: Int = 0,
    val spotify_url: String? = null,
    val status: String? = null,
    val is_owner: Boolean = false,
    val saved: Boolean = false,
    val track_ids: List<String> = emptyList(),
)

@Serializable
data class Playlist(
    val id: String,
    val name: String = "",
    val description: String = "",
    val artwork_url: String? = null,
    val owner_id: String = "",
    val owner_name: String = "",
    val visibility: String = "private",
    val track_count: Int = 0,
    val is_owner: Boolean = false,
)

@Serializable
data class ApkRelease(
    val id: String = "",
    val version_name: String = "",
    val version_code: Int = 0,
    val file_url: String = "",
    val file_size: Long? = null,
    val release_notes: String = "",
    val release_date: String? = null,
)

@Serializable
data class ApplicationStatus(
    val id: String = "",
    val status: String = "pending",
    val artist_name: String = "",
    val created_date: String? = null,
    val decision_note: String = "",
)

@Serializable
data class Me(
    val id: String,
    val username: String = "",
    val display_name: String = "",
    val avatar_url: String? = null,
    val banner_url: String? = null,
    val bio: String = "",
    val genre: String? = null,
    val is_musician: Boolean = false,
    val follower_count: Long = 0,
    val following_count: Long = 0,
    val email: String = "",
    val wave_role: String = "listener",
    val account_status: String = "active",
    val is_admin: Boolean = false,
    val is_owner: Boolean = false,
    val can_publish: Boolean = false,
    val musician_suspended: Boolean = false,
    val favourites_public: Boolean = true,
    val application: ApplicationStatus? = null,
) {
    val suspended get() = account_status == "suspended"
    val roleLabel get() = when {
        is_owner -> "Owner"
        is_admin -> "Wave Admin"
        wave_role == "musician" -> "Wave Musician"
        else -> "Wave Listener"
    }
}

@Serializable
data class HomeFeed(
    val announcement: String = "",
    val featured_tracks: List<Track> = emptyList(),
    val featured_artists: List<Artist> = emptyList(),
    val featured_playlists: List<Playlist> = emptyList(),
    val featured_albums: List<Album> = emptyList(),
    val trending: List<Track> = emptyList(),
    val recent: List<Track> = emptyList(),
    val new_releases: List<Album> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val recommended: List<Track> = emptyList(),
    val recently_played: List<Track> = emptyList(),
    val genres: List<String> = emptyList(),
)

@Serializable
data class SearchResults(
    val tracks: List<Track> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val genres: List<String> = emptyList(),
) {
    val isEmpty get() = tracks.isEmpty() && artists.isEmpty() && albums.isEmpty() && playlists.isEmpty() && genres.isEmpty()
}

@Serializable
data class GenrePage(val genre: String = "", val tracks: List<Track> = emptyList(), val albums: List<Album> = emptyList())

@Serializable
data class TrackPage(val track: Track, val artist: Artist? = null, val album: Album? = null, val more_by_artist: List<Track> = emptyList())

@Serializable
data class ArtistPage(
    val artist: Artist,
    val popular: List<Track> = emptyList(),
    val tracks: List<Track> = emptyList(),
    val releases: List<Album> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val favourites: List<Track> = emptyList(),
    val total_plays: Long = 0,
)

@Serializable
data class AlbumPage(val album: Album, val tracks: List<Track> = emptyList(), val total_duration_sec: Int = 0)

@Serializable
data class PlaylistPage(val playlist: Playlist, val tracks: List<Track> = emptyList(), val total_duration_sec: Int = 0)

@Serializable
data class LibraryPage(
    val playlists: List<Playlist> = emptyList(),
    val liked_tracks: List<Track> = emptyList(),
    val saved_albums: List<Album> = emptyList(),
    val following: List<Artist> = emptyList(),
    val recently_played: List<Track> = emptyList(),
)

@Serializable
data class StreamUrl(val url: String, val expires_at: String? = null)

@Serializable
data class DayPlays(val date: String, val plays: Int = 0)

@Serializable
data class StudioStats(
    val total_plays: Long = 0,
    val total_likes: Long = 0,
    val followers: Long = 0,
    val published: Int = 0,
    val private: Int = 0,
    val drafts: Int = 0,
    val taken_down: Int = 0,
    val plays_28d: List<DayPlays> = emptyList(),
    val top_tracks: List<Track> = emptyList(),
)

@Serializable
data class StudioLimits(val uploads_enabled: Boolean = true, val max_upload_mb: Int = 50)

@Serializable
data class StudioPage(
    val artist: Artist? = null,
    val tracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val stats: StudioStats = StudioStats(),
    val limits: StudioLimits = StudioLimits(),
)

@Serializable
data class UploadResult(val id: String = "", val kind: String = "", val file_ref: String, val file_name: String = "", val size: Long = 0)

@Serializable
data class LikeResult(val liked: Boolean, val like_count: Long = 0)

@Serializable
data class FollowResult(val followed: Boolean, val follower_count: Long = 0)

@Serializable
data class SavedResult(val saved: Boolean)

@Serializable
data class Settings(
    val announcement: String = "",
    val uploads_enabled: Boolean = true,
    val applications_open: Boolean = true,
    val max_upload_mb: Int = 50,
    val spotify_links_enabled: Boolean = true,
    val content_policy: String = "",
    val copyright_policy: String = "",
    val apk: ApkRelease? = null,
)

@Serializable
data class GrowthWeek(val week: String, val users: Int = 0, val tracks: Int = 0, val plays: Int = 0)

@Serializable
data class AdminStats(
    val total_users: Int = 0,
    val listeners: Int = 0,
    val musicians: Int = 0,
    val admins: Int = 0,
    val suspended: Int = 0,
    val pending_applications: Int = 0,
    val open_reports: Int = 0,
    val uploaded_tracks: Int = 0,
    val public_tracks: Int = 0,
    val private_tracks: Int = 0,
    val draft_tracks: Int = 0,
    val taken_down_tracks: Int = 0,
    val plays: Long = 0,
    val likes: Int = 0,
    val follows: Int = 0,
    val playlists: Int = 0,
    val growth: List<GrowthWeek> = emptyList(),
)

@Serializable
data class AdminApplication(
    val id: String,
    val user_id: String = "",
    val email: String = "",
    val username: String = "",
    val artist_name: String = "",
    val genre: String = "",
    val bio: String = "",
    val links: String = "",
    val sample_url: String? = null,
    val message: String = "",
    val status: String = "pending",
    val admin_notes: String = "",
    val created_date: String? = null,
    val profile: Artist? = null,
)

@Serializable
data class AdminReport(
    val id: String,
    val target_type: String = "",
    val target_id: String = "",
    val reason: String = "",
    val details: String = "",
    val contact_email: String? = null,
    val status: String = "open",
    val admin_notes: String = "",
    val created_date: String? = null,
)
