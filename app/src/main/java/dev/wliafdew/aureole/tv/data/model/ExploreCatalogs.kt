package dev.wliafdew.aureole.tv.data.model

import java.io.Serializable

data class ExploreCatalogQuery(
    val q: String? = null,
    val provider: String? = null,
    val kind: String? = null,
    val genres: List<String> = emptyList(),
    val genreMode: String? = null,
    val countries: List<String> = emptyList(),
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val minRating: Float? = null,
    val sort: String? = null,
    val applyPrefs: Boolean = false,
    val page: Int = 1,
    val limit: Int = 24,
) : Serializable

data class StreamingPlatform(
    val id: String,
    val name: String,
    val subtitle: String,
    val assetPath: String,
    val accentColorHex: String,
    val tone: String,
)

data class MoodCollection(
    val id: String,
    val eyebrow: String,
    val title: String,
    val subtitle: String,
    val tone: String,
    val query: ExploreCatalogQuery,
)

data class ExploreCollectionSpec(
    val id: String,
    val eyebrow: String,
    val title: String,
    val subtitle: String,
    val tone: String = "violet",
    val logoAssetPath: String? = null,
    val query: ExploreCatalogQuery,
) : Serializable

data class StreamingShelf(
    val platform: StreamingPlatform,
    val items: List<ExploreTitle>,
)

data class ExploreHomeShelves(
    val discovery: ExploreDiscoveryResponse? = null,
    val forYou: ExploreForYouResponse? = null,
    val because: ExploreBecauseShelf? = null,
    val streaming: List<StreamingShelf> = emptyList(),
) {
    val hasAnyContent: Boolean
        get() = !discovery?.byYear?.items.isNullOrEmpty() ||
            !discovery?.byRating?.items.isNullOrEmpty() ||
            streaming.isNotEmpty() ||
            !discovery?.trending.isNullOrEmpty() ||
            !forYou?.items.isNullOrEmpty() ||
            !discovery?.hiddenGems.isNullOrEmpty() ||
            !discovery?.acclaimed.isNullOrEmpty()
}

object ExploreCatalogs {
    val STREAMING_PLATFORMS: List<StreamingPlatform> = listOf(
        StreamingPlatform("netflix", "Netflix", "Top 10 trên Netflix", "file:///android_asset/streaming/netflix.svg", "#57E50914", "crimson"),
        StreamingPlatform("amazon-prime-video", "Prime Video", "Top 10 trên Prime Video", "file:///android_asset/streaming/amazon-prime-video.svg", "#5200A8E1", "cobalt"),
        StreamingPlatform("apple-tv-plus", "Apple TV+", "Top 10 trên Apple TV+", "file:///android_asset/streaming/apple-tv-plus.svg", "#48B4C3DC", "violet"),
        StreamingPlatform("disney-plus", "Disney+", "Top 10 trên Disney+", "file:///android_asset/streaming/disney-plus.svg", "#571F80E0", "cobalt"),
        StreamingPlatform("hulu", "Hulu", "Top 10 trên Hulu", "file:///android_asset/streaming/hulu.svg", "#481CE783", "emerald"),
        StreamingPlatform("hbo-max", "HBO Max", "Top 10 trên HBO Max", "file:///android_asset/streaming/hbo-max.svg", "#619565F8", "violet"),
        StreamingPlatform("paramount-plus-premium", "Paramount+", "Top 10 trên Paramount+", "file:///android_asset/streaming/paramount-plus-premium.svg", "#570064FF", "cobalt"),
        StreamingPlatform("peacock", "Peacock", "Top 10 trên Peacock", "file:///android_asset/streaming/peacock.svg", "#4DF59E0B", "amber"),
    )

    val MOOD_COLLECTIONS: List<MoodCollection> = listOf(
        MoodCollection(
            id = "crime-noir",
            eyebrow = "Căng thẳng & Tối màu",
            title = "Hình sự & Đấu trí Noir",
            subtitle = "Tội phạm, băng đảng & những vụ điều tra nghẹt thở",
            tone = "crimson",
            query = ExploreCatalogQuery(
                genres = listOf("hinh-su", "tam-ly"),
                genreMode = "all",
                minRating = 6.5f,
                sort = "recommended",
            ),
        ),
        MoodCollection(
            id = "mind-bend",
            eyebrow = "Cú twist bất ngờ",
            title = "Viễn tưởng hack não",
            subtitle = "Vòng lặp thời gian, phản địa đàng & bí ẩn khó đoán",
            tone = "cobalt",
            query = ExploreCatalogQuery(
                genres = listOf("vien-tuong", "bi-an"),
                genreMode = "any",
                minRating = 6.5f,
                sort = "recommended",
            ),
        ),
        MoodCollection(
            id = "korean-gold",
            eyebrow = "K-Cinema đỉnh cao",
            title = "Tuyệt tác Hàn Quốc",
            subtitle = "Phim lẻ & phim bộ Hàn Quốc điểm đánh giá cao",
            tone = "violet",
            query = ExploreCatalogQuery(
                countries = listOf("han-quoc"),
                minRating = 7.0f,
                sort = "recommended",
            ),
        ),
        MoodCollection(
            id = "cozy-laugh",
            eyebrow = "Nhẹ nhàng & Ấm áp",
            title = "Hài hước & Tình cảm",
            subtitle = "Duyên dáng, dễ xem cho buổi tối thư giãn",
            tone = "amber",
            query = ExploreCatalogQuery(
                genres = listOf("hai-huoc", "tinh-cam"),
                genreMode = "all",
                minRating = 6.5f,
                sort = "recommended",
            ),
        ),
        MoodCollection(
            id = "epic-anime",
            eyebrow = "Thế giới hoạt hình",
            title = "Anime sử thi đỉnh cao",
            subtitle = "Hành động, giả tưởng & phiêu lưu xuất sắc nhất",
            tone = "emerald",
            query = ExploreCatalogQuery(
                kind = "anime",
                minRating = 7.0f,
                sort = "recommended",
            ),
        ),
        MoodCollection(
            id = "dark-horror",
            eyebrow = "Sau nửa đêm",
            title = "Kinh dị & Bí ẩn đêm khuya",
            subtitle = "Siêu nhiên rùng rợn & kịch tính nghẹt thở",
            tone = "rose",
            query = ExploreCatalogQuery(
                genres = listOf("kinh-di", "bi-an"),
                genreMode = "any",
                minRating = 6.0f,
                sort = "recommended",
            ),
        ),
    )

    fun specForPlatform(platform: StreamingPlatform): ExploreCollectionSpec = ExploreCollectionSpec(
        id = "platform:${platform.id}",
        eyebrow = "Nền tảng trực tuyến",
        title = platform.subtitle,
        subtitle = "Bảng xếp hạng phim mới & thịnh hành trên ${platform.name}",
        tone = platform.tone,
        logoAssetPath = platform.assetPath,
        query = ExploreCatalogQuery(
            provider = platform.id,
            kind = "movie",
            sort = "streaming",
            limit = 30,
        ),
    )

    fun specForMood(mood: MoodCollection): ExploreCollectionSpec = ExploreCollectionSpec(
        id = "mood:${mood.id}",
        eyebrow = mood.eyebrow,
        title = mood.title,
        subtitle = mood.subtitle,
        tone = mood.tone,
        query = mood.query.copy(limit = 30),
    )

    fun specTrending(): ExploreCollectionSpec = ExploreCollectionSpec(
        id = "trending",
        eyebrow = "Đang hot nhất",
        title = "Xu hướng & Phim mới nổi",
        subtitle = "Phim nổi bật 2025–2026 xếp theo độ hợp gu",
        tone = "crimson",
        query = ExploreCatalogQuery(
            yearFrom = 2025,
            yearTo = 2026,
            minRating = 6.0f,
            sort = "recommended",
            applyPrefs = true,
            limit = 30,
        ),
    )

    fun specForYou(): ExploreCollectionSpec = ExploreCollectionSpec(
        id = "for-you",
        eyebrow = "Chọn lọc cho bạn",
        title = "Gợi ý cho bạn",
        subtitle = "Phim lẻ & phim bộ xếp theo độ hợp gu nhất",
        tone = "violet",
        query = ExploreCatalogQuery(
            sort = "recommended",
            applyPrefs = true,
            limit = 30,
        ),
    )

    fun specHiddenGems(): ExploreCollectionSpec = ExploreCollectionSpec(
        id = "hidden-gems",
        eyebrow = "Viên ngọc ẩn",
        title = "Phim hay ít người biết",
        subtitle = "Phim điểm cao ★ 7.4+ hợp gu của bạn",
        tone = "emerald",
        query = ExploreCatalogQuery(
            minRating = 7.4f,
            sort = "recommended",
            applyPrefs = true,
            limit = 30,
        ),
    )

    fun specForShelf(shelf: ExploreCuratedShelf): ExploreCollectionSpec = ExploreCollectionSpec(
        id = shelf.id.ifBlank { "taste" },
        eyebrow = "Gợi ý theo gu của bạn",
        title = shelf.title,
        subtitle = shelf.subtitle,
        tone = if (shelf.id == "taste_by_year") "cobalt" else "violet",
        query = ExploreCatalogQuery(
            genres = shelf.genres,
            genreMode = if (shelf.genres.isNotEmpty()) "any" else null,
            yearFrom = shelf.yearFrom.takeIf { it > 0 },
            yearTo = shelf.yearTo.takeIf { it > 0 },
            sort = shelf.sort.ifBlank { "rating" },
            limit = 30,
        ),
    )

    fun specAcclaimed(): ExploreCollectionSpec = ExploreCollectionSpec(
        id = "acclaimed",
        eyebrow = "Đánh giá cao nhất",
        title = "Kinh điển điểm cao",
        subtitle = "Tác phẩm đạt điểm đánh giá 8.0+",
        tone = "amber",
        query = ExploreCatalogQuery(
            minRating = 8.0f,
            sort = "rating",
            limit = 30,
        ),
    )
}
