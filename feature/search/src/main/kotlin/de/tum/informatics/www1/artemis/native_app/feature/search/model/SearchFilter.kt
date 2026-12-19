package de.tum.informatics.www1.artemis.native_app.feature.search.model

/**
 * The categories a search can be restricted to, with the result types each one asks the server for.
 */
enum class SearchFilter(val apiTypes: List<SearchResultType>) {
    Exercises(listOf(SearchResultType.Exercise)),
    Lectures(listOf(SearchResultType.Lecture, SearchResultType.LectureUnit)),
    Faq(listOf(SearchResultType.Faq)),
    Communication(listOf(SearchResultType.Post, SearchResultType.AnswerPost, SearchResultType.Channel))
}

enum class SearchScope {
    /** Only the course the search was opened in. */
    Course,

    /** All courses the user can access. */
    Global
}
