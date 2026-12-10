package com.tk.quicksearch.search.files

import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.search.models.FileTypeUtils
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.utils.DefaultSearchMatcher
import com.tk.quicksearch.search.utils.FileClassifier
import com.tk.quicksearch.search.utils.FileUtils
import com.tk.quicksearch.search.utils.RecentResultRankingUtils
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import java.util.Locale

object FileSearchAlgorithm {

    fun search(
            fullList: List<DeviceFile>,
            query: String,
            enabledFileTypes: Set<FileType>,
            excludedFileUris: Set<String>,
            excludedFileExtensions: Set<String>,
            folderWhitelistPatterns: Set<String>,
            folderBlacklistPatterns: Set<String>,
            showFolders: Boolean,
            showSystemFiles: Boolean,
            fileNicknames: Map<String, String?>,
            recentFileScores: Map<String, Int> = emptyMap(),
            fileOpenCounts: Map<String, Int> = emptyMap(),
            secondaryRankingSignal: SecondaryRankingSignal = SecondaryRankingSignal.DEFAULT,
            resultLimit: Int = 25,
    ): List<DeviceFile> {
        val normalizedQuery = SearchTextNormalizer.normalizeQueryWhitespace(query)
        val filteredFiles =
                filterCandidates(
                        fullList = fullList,
                        query = query,
                        enabledFileTypes = enabledFileTypes,
                        excludedFileUris = excludedFileUris,
                        excludedFileExtensions = excludedFileExtensions,
                        folderWhitelistPatterns = folderWhitelistPatterns,
                        folderBlacklistPatterns = folderBlacklistPatterns,
                        showFolders = showFolders,
                        showSystemFiles = showSystemFiles,
                )

        return rankFiles(
                filteredFiles,
                SearchQueryContext.fromRawQuery(normalizedQuery),
                fileNicknames,
                recentFileScores,
                fileOpenCounts,
                secondaryRankingSignal,
        ).take(resultLimit)
    }

    fun search(
            fullList: List<DeviceFile>,
            queryContext: SearchQueryContext,
            enabledFileTypes: Set<FileType>,
            excludedFileUris: Set<String>,
            excludedFileExtensions: Set<String>,
            folderWhitelistPatterns: Set<String>,
            folderBlacklistPatterns: Set<String>,
            showFolders: Boolean,
            showSystemFiles: Boolean,
            fileNicknames: Map<String, String?>,
            recentFileScores: Map<String, Int> = emptyMap(),
            fileOpenCounts: Map<String, Int> = emptyMap(),
            secondaryRankingSignal: SecondaryRankingSignal = SecondaryRankingSignal.DEFAULT,
            resultLimit: Int = 25,
            extensionQuery: FileExtensionQuery? = null,
    ): List<DeviceFile> {
        val filteredFiles =
                filterCandidates(
                        fullList = fullList,
                        query = queryContext.normalizedQuery,
                        extensionQuery = extensionQuery,
                        enabledFileTypes = enabledFileTypes,
                        excludedFileUris = excludedFileUris,
                        excludedFileExtensions = excludedFileExtensions,
                        folderWhitelistPatterns = folderWhitelistPatterns,
                        folderBlacklistPatterns = folderBlacklistPatterns,
                        showFolders = showFolders,
                        showSystemFiles = showSystemFiles,
                )

        return rankFiles(
            filteredFiles,
            queryContext,
            fileNicknames,
            recentFileScores,
            fileOpenCounts,
            secondaryRankingSignal,
        ).take(resultLimit)
    }

    fun filterCandidates(
            fullList: List<DeviceFile>,
            query: String,
            enabledFileTypes: Set<FileType>,
            excludedFileUris: Set<String>,
            excludedFileExtensions: Set<String>,
            folderWhitelistPatterns: Set<String>,
            folderBlacklistPatterns: Set<String>,
            showFolders: Boolean,
            showSystemFiles: Boolean,
            extensionQuery: FileExtensionQuery? = null,
    ): List<DeviceFile> {
        if (extensionQuery == null) {
            if (query.isBlank()) return emptyList()
            val normalizedQuery = SearchTextNormalizer.normalizeQueryWhitespace(query)
            if (normalizedQuery.length < 2) return emptyList()
        }

        return filterVisible(
                fullList = fullList,
                enabledFileTypes = enabledFileTypes,
                excludedFileUris = excludedFileUris,
                excludedFileExtensions = excludedFileExtensions,
                folderWhitelistPatterns = folderWhitelistPatterns,
                folderBlacklistPatterns = folderBlacklistPatterns,
                showFolders = showFolders,
                showSystemFiles = showSystemFiles,
                extensionQuery = extensionQuery,
        )
    }

    /** Applies the user's file visibility settings without any query matching. */
    fun filterVisible(
            fullList: List<DeviceFile>,
            enabledFileTypes: Set<FileType>,
            excludedFileUris: Set<String>,
            excludedFileExtensions: Set<String>,
            folderWhitelistPatterns: Set<String>,
            folderBlacklistPatterns: Set<String>,
            showFolders: Boolean,
            showSystemFiles: Boolean,
            extensionQuery: FileExtensionQuery? = null,
    ): List<DeviceFile> =
            fullList.filter(
                    visibilityPredicate(
                            enabledFileTypes = enabledFileTypes,
                            excludedFileUris = excludedFileUris,
                            excludedFileExtensions = excludedFileExtensions,
                            folderWhitelistPatterns = folderWhitelistPatterns,
                            folderBlacklistPatterns = folderBlacklistPatterns,
                            showFolders = showFolders,
                            showSystemFiles = showSystemFiles,
                            extensionQuery = extensionQuery,
                    ),
            )

    /** Builds the visibility check once so it can be applied while scanning a cursor. */
    fun visibilityPredicate(
            enabledFileTypes: Set<FileType>,
            excludedFileUris: Set<String>,
            excludedFileExtensions: Set<String>,
            folderWhitelistPatterns: Set<String>,
            folderBlacklistPatterns: Set<String>,
            showFolders: Boolean,
            showSystemFiles: Boolean,
            extensionQuery: FileExtensionQuery? = null,
    ): (DeviceFile) -> Boolean {
        val pathMatcher =
                FolderPathPatternMatcher.createPathMatcher(
                        whitelistPatterns = folderWhitelistPatterns,
                        blacklistPatterns = folderBlacklistPatterns,
                )

        return filter@{ file ->
            if (extensionQuery?.matchesFileName(file.displayName, file.isDirectory) == false) {
                return@filter false
            }
            val isSystem = FileClassifier.isSystemFolder(file) || FileClassifier.isSystemFile(file)

            if (file.isDirectory) {
                if (!showFolders) return@filter false
            } else {
                val fileType = FileTypeUtils.getFileType(file)
                if (fileType !in enabledFileTypes) return@filter false
                if (fileType == FileType.OTHER && isSystem) return@filter false

                val isApk = isApkFile(file)
                if (isApk && FileType.APKS !in enabledFileTypes) return@filter false
            }

            if (isSystem && !showSystemFiles) return@filter false

            val isHidden = file.displayName.startsWith(".")
            if (isHidden && !showSystemFiles) return@filter false

            if (!showSystemFiles && FileClassifier.isInTrashFolder(file)) return@filter false

            !excludedFileUris.contains(file.uri.toString()) &&
                    pathMatcher(file) &&
                    !FileUtils.isFileExtensionExcluded(
                            file.displayName,
                            excludedFileExtensions,
                    )
        }
    }

    private fun rankFiles(
            files: List<DeviceFile>,
            queryContext: SearchQueryContext,
            fileNicknames: Map<String, String?>,
            recentFileScores: Map<String, Int>,
            fileOpenCounts: Map<String, Int>,
            secondaryRankingSignal: SecondaryRankingSignal,
    ): List<DeviceFile> {
        if (files.isEmpty()) return emptyList()
        val preparedQuery = FileSearchPolicy.prepareQuery(queryContext)
        if (preparedQuery.isBlank) return emptyList()

        return files
                .distinctBy { it.uri.toString() }
                .mapNotNull { file ->
                    val uriString = file.uri.toString()
                    val nickname = fileNicknames[uriString]
                    val priority =
                            FileSearchPolicy.matchPriority(file.displayName, nickname, preparedQuery)
                    if (!DefaultSearchMatcher.isMatch(priority)) {
                        null
                    } else {
                        file to priority
                    }
                }
                .sortedWith(
                        RecentResultRankingUtils.matchThenRecencyThenAlphabeticalComparator(
                                recencyScores = recentFileScores,
                                openCounts = fileOpenCounts,
                                secondaryRankingSignal = secondaryRankingSignal,
                                keySelector = { it.uri.toString() },
                                labelSelector = { it.displayName },
                        ),
                )
                .map { it.first }
    }

    private fun isApkFile(deviceFile: DeviceFile): Boolean {
        val mime = deviceFile.mimeType
        if (mime != null && mime.equals("application/vnd.android.package-archive", ignoreCase = true)) {
            return true
        }
        return deviceFile.displayName.endsWith(".apk", ignoreCase = true)
    }
}
