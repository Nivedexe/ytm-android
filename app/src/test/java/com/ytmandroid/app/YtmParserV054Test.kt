package com.ytmandroid.app

import com.ytmandroid.app.data.api.YtmParser
import com.ytmandroid.app.data.model.BrowseTarget
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtmParserV054Test {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun pickAudioStream_detectsLiveHlsBroadcast() {
        val raw = """
            {
              "playabilityStatus": {
                "status": "OK",
                "liveStreamability": { "liveStreamabilityRenderer": { "videoId": "live123" } }
              },
              "videoDetails": {
                "videoId": "live123",
                "isLive": true,
                "isLiveContent": true
              },
              "streamingData": {
                "hlsManifestUrl": "https://manifest.googlevideo.com/api/manifest/hls_variant/live123/index.m3u8"
              }
            }
        """.trimIndent()
        val stream = YtmParser.pickAudioStream(json.parseToJsonElement(raw).jsonObject, "UA")
        assertNotNull(stream)
        assertTrue(stream!!.isHls)
        assertTrue(stream.isLive)
        assertEquals(0L, stream.durationMs)
        assertEquals("LIVE • HLS", stream.codecLabel)
    }

    @Test
    fun describePlayabilityError_explainsBotCheckAndUploadedPremiumRequirement() {
        val botCheck = """
            {
              "playabilityStatus": {
                "status": "LOGIN_REQUIRED",
                "reason": "Sign in to confirm you're not a bot"
              }
            }
        """.trimIndent()
        val uploadUnavailable = """
            {
              "playabilityStatus": {
                "status": "UNPLAYABLE",
                "reason": "Video unavailable"
              }
            }
        """.trimIndent()
        val ok = """{ "playabilityStatus": { "status": "OK" } }"""

        assertEquals(
            "YouTube requested a bot check. Try switching networks or signing in.",
            YtmParser.describePlayabilityError(json.parseToJsonElement(botCheck).jsonObject, isUploadedTrack = false)
        )
        assertEquals(
            "Uploaded songs require YouTube Music Premium in this app.",
            YtmParser.describePlayabilityError(json.parseToJsonElement(uploadUnavailable).jsonObject, isUploadedTrack = true)
        )
        assertNull(YtmParser.describePlayabilityError(json.parseToJsonElement(ok).jsonObject))
    }

    @Test
    fun parseHome_readsSpeedDialLockupGridAndDeduplicatesLegacyCarousel() {
        val raw = """
            {
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [
                            {
                              "musicCarouselShelfRenderer": {
                                "header": {
                                  "musicCarouselShelfBasicHeaderRenderer": {
                                    "title": { "runs": [{ "text": "Listen again" }] },
                                    "moreContentButton": {
                                      "buttonRenderer": {
                                        "navigationEndpoint": {
                                          "browseEndpoint": { "browseId": "FEmusic_listen_again" }
                                        }
                                      }
                                    }
                                  }
                                },
                                "contents": [{
                                  "musicTwoRowItemRenderer": {
                                    "title": { "runs": [{ "text": "Old Card" }] },
                                    "subtitle": { "runs": [{ "text": "Legacy Artist" }] },
                                    "navigationEndpoint": { "watchEndpoint": { "videoId": "old1" } }
                                  }
                                }]
                              }
                            },
                            {
                              "musicGridCarouselShelfViewModel": {
                                "header": {
                                  "sectionHeaderViewModel": {
                                    "headline": { "content": "Speed dial" }
                                  }
                                },
                                "contents": [{
                                  "lockupViewModel": {
                                    "contentType": "LOCKUP_CONTENT_TYPE_SPEED_DIAL",
                                    "contentImage": {
                                      "thumbnailViewModel": {
                                        "image": {
                                          "sources": [{ "url": "https://lh3.googleusercontent.com/art=w120-h120", "width": 120, "height": 120 }]
                                        }
                                      }
                                    },
                                    "metadata": {
                                      "lockupMetadataViewModel": {
                                        "title": { "content": "Midnight City" },
                                        "metadata": {
                                          "contentMetadataViewModel": {
                                            "metadataRows": [{
                                              "metadataParts": [{
                                                "text": {
                                                  "content": "M83",
                                                  "commandRuns": [{
                                                    "startIndex": 0,
                                                    "length": 3,
                                                    "onTap": {
                                                      "innertubeCommand": {
                                                        "browseEndpoint": {
                                                          "browseId": "UC_M83",
                                                          "browseEndpointContextSupportedConfigs": {
                                                            "browseEndpointContextMusicConfig": {
                                                              "pageType": "MUSIC_PAGE_TYPE_ARTIST"
                                                            }
                                                          }
                                                        }
                                                      }
                                                    }
                                                  }]
                                                }
                                              }]
                                            }]
                                          }
                                        }
                                      }
                                    },
                                    "rendererContext": {
                                      "commandContext": {
                                        "onTap": {
                                          "innertubeCommand": {
                                            "watchEndpoint": { "videoId": "m83_vid" }
                                          }
                                        }
                                      }
                                    }
                                  }
                                }]
                              }
                            }
                          ]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val home = YtmParser.parseHome(json.parseToJsonElement(raw).jsonObject)
        assertEquals(1, home.shelves.size)
        assertEquals("Speed dial", home.shelves[0].title)
        val card = home.shelves[0].cards[0]
        assertEquals("Midnight City", card.title)
        assertEquals("M83", card.subtitle)
        val target = card.target as BrowseTarget.Song
        assertEquals("m83_vid", target.track.id)
        assertEquals("M83", target.track.artist)
    }

    @Test
    fun playlistContinuation_supportsVoteSortedCommandExecutorAndAppendActions() {
        val rowJson = """
            {
              "musicResponsiveListItemRenderer": {
                "playlistItemData": { "videoId": "track1" },
                "flexColumns": [
                  { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Song One" }] } } },
                  { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Artist One" }] } } }
                ]
              }
            }
        """.trimIndent()
        val voteContItem = """
            {
              "continuationItemRenderer": {
                "continuationEndpoint": {
                  "commandExecutorCommand": {
                    "commands": [
                      { "playlistVotingRefreshPopupCommand": {} },
                      { "continuationCommand": { "token": "NEXT_101" } }
                    ]
                  }
                }
              }
            }
        """.trimIndent()
        val contResp = """
            {
              "onResponseReceivedActions": [{
                "appendContinuationItemsAction": {
                  "continuationItems": [
                    $rowJson,
                    $voteContItem
                  ]
                }
              }]
            }
        """.trimIndent()

        val (tracks, next) = YtmParser.parsePlaylistContinuation(json.parseToJsonElement(contResp).jsonObject)
        assertEquals(1, tracks.size)
        assertEquals("track1", tracks[0].id)
        assertEquals("NEXT_101", next)
    }

    @Test
    fun parseSearchSuggestions_supportsLegacyAndSectionListShelfShapes() {
        val legacy = """
            {
              "contents": [{
                "searchSuggestionsSectionRenderer": {
                  "contents": [
                    { "historySuggestionRenderer": { "suggestion": { "runs": [{ "text": "lofi beats" }] } } },
                    { "searchSuggestionRenderer": { "suggestion": { "runs": [{ "text": "love songs" }] } } }
                  ]
                }
              }]
            }
        """.trimIndent()
        val modern = """
            {
              "contents": [{
                "sectionListRenderer": {
                  "contents": [{
                    "musicShelfRenderer": {
                      "contents": [
                        { "historySuggestionRenderer": { "suggestion": { "runs": [{ "text": "lofi beats" }] } } },
                        { "musicResponsiveListItemRenderer": {} },
                        { "searchSuggestionRenderer": { "suggestion": { "runs": [{ "text": "love songs" }] } } }
                      ]
                    }
                  }]
                }
              }]
            }
        """.trimIndent()

        assertEquals(listOf("lofi beats", "love songs"), YtmParser.parseSearchSuggestions(json.parseToJsonElement(legacy).jsonObject))
        assertEquals(listOf("lofi beats", "love songs"), YtmParser.parseSearchSuggestions(json.parseToJsonElement(modern).jsonObject))
    }
}
