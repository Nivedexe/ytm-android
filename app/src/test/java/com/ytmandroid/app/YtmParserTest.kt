package com.ytmandroid.app

import com.ytmandroid.app.data.api.YtmParser
import com.ytmandroid.app.data.model.BrowseTarget
import com.ytmandroid.app.data.model.SearchFilter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class YtmParserTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parseHome_extractsChipsShelvesAndContinuation() {
        val raw = """
            {
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "header": {
                            "chipCloudRenderer": {
                              "chips": [{
                                "chipCloudChipRenderer": {
                                  "text": { "runs": [{ "text": "Energize" }] },
                                  "isSelected": false,
                                  "navigationEndpoint": { "browseEndpoint": { "params": "chip1" } }
                                }
                              }]
                            }
                          },
                          "contents": [
                            {
                              "musicCarouselShelfRenderer": {
                                "header": {
                                  "musicCarouselShelfBasicHeaderRenderer": {
                                    "title": { "runs": [{ "text": "Quick picks" }] }
                                  }
                                },
                                "contents": [{
                                  "musicResponsiveListItemRenderer": {
                                    "playlistItemData": { "videoId": "vid123" },
                                    "flexColumns": [
                                      { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Espresso" }] } } },
                                      { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Sabrina Carpenter", "navigationEndpoint": { "browseEndpoint": { "browseId": "UC1", "browseEndpointContextSupportedConfigs": { "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_ARTIST" } } } } }] } } }
                                    ],
                                    "thumbnail": { "musicThumbnailRenderer": { "thumbnail": { "thumbnails": [{ "url": "https://img/1.jpg" }] } } }
                                  }
                                }]
                              }
                            },
                            {
                              "musicCarouselShelfRenderer": {
                                "header": {
                                  "musicCarouselShelfBasicHeaderRenderer": {
                                    "title": { "runs": [{ "text": "Recommended albums" }] }
                                  }
                                },
                                "contents": [{
                                  "musicTwoRowItemRenderer": {
                                    "title": { "runs": [{ "text": "Short n Sweet" }] },
                                    "subtitle": { "runs": [{ "text": "Album • Sabrina Carpenter" }] },
                                    "navigationEndpoint": {
                                      "browseEndpoint": {
                                        "browseId": "MPRE123",
                                        "browseEndpointContextSupportedConfigs": {
                                          "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_ALBUM" }
                                        }
                                      }
                                    },
                                    "thumbnailRenderer": { "musicThumbnailRenderer": { "thumbnail": { "thumbnails": [{ "url": "//img/alb.jpg" }] } } }
                                  }
                                }]
                              }
                            }
                          ],
                          "continuations": [{ "nextContinuationData": { "continuation": "cont_tok" } }]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val home = YtmParser.parseHome(json.parseToJsonElement(raw).jsonObject)
        assertEquals(1, home.chips.size)
        assertEquals("Energize", home.chips[0].title)
        assertEquals("chip1", home.chips[0].params)
        assertEquals(2, home.shelves.size)
        assertEquals("vid123", home.shelves[0].songs[0].id)
        assertEquals("Sabrina Carpenter", home.shelves[0].songs[0].artist)
        assertEquals("https://img/alb.jpg", home.shelves[1].cards[0].thumbnailUrl)
        assertEquals(BrowseTarget.Album("MPRE123"), home.shelves[1].cards[0].target)
        assertEquals("cont_tok", home.continuation)
    }

    @Test
    fun parseSearch_parsesSongsAndAlbums() {
        val songRaw = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicShelfRenderer": {
                              "contents": [{
                                "musicResponsiveListItemRenderer": {
                                  "playlistItemData": { "videoId": "song1" },
                                  "badges": [{ "musicInlineBadgeRenderer": { "icon": { "iconType": "MUSIC_EXPLICIT_BADGE" } } }],
                                  "flexColumns": [
                                    { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Midnight" }] } } },
                                    { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [
                                      { "text": "Artist A", "navigationEndpoint": { "browseEndpoint": { "browseEndpointContextSupportedConfigs": { "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_ARTIST" } } } } },
                                      { "text": " • " },
                                      { "text": "3:15" }
                                    ] } } }
                                  ]
                                }
                              }],
                              "continuations": [{ "nextContinuationData": { "continuation": "next_s" } }]
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val songRes = YtmParser.parseSearch(json.parseToJsonElement(songRaw).jsonObject, SearchFilter.SONGS)
        assertEquals(1, songRes.tracks.size)
        assertEquals("song1", songRes.tracks[0].id)
        assertEquals("Artist A", songRes.tracks[0].artist)
        assertEquals(195, songRes.tracks[0].durationSec)
        assertTrue(songRes.tracks[0].explicit)
        assertEquals("next_s", songRes.continuation)

        val albumRaw = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicShelfRenderer": {
                              "contents": [{
                                "musicResponsiveListItemRenderer": {
                                  "navigationEndpoint": {
                                    "browseEndpoint": {
                                      "browseId": "MPRE99",
                                      "browseEndpointContextSupportedConfigs": {
                                        "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_ALBUM" }
                                      }
                                    }
                                  },
                                  "flexColumns": [
                                    { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Night Album" }] } } },
                                    { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Album • 2026" }] } } }
                                  ]
                                }
                              }]
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()
        val albumRes = YtmParser.parseSearch(json.parseToJsonElement(albumRaw).jsonObject, SearchFilter.ALBUMS)
        assertEquals(1, albumRes.cards.size)
        assertEquals(BrowseTarget.Album("MPRE99"), albumRes.cards[0].target)
    }

    @Test
    fun parseAlbum_and_parseRadio() {
        val albumRaw = """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicResponsiveHeaderRenderer": {
                              "title": { "runs": [{ "text": "Starlight" }] },
                              "subtitle": { "runs": [{ "text": "Album" }, { "text": " • " }, { "text": "2026" }] },
                              "straplineTextOne": { "runs": [{ "text": "Nova" }] },
                              "thumbnail": { "musicThumbnailRenderer": { "thumbnail": { "thumbnails": [{ "url": "https://img/a.jpg" }] } } }
                            }
                          }]
                        }
                      }
                    }
                  }],
                  "secondaryContents": {
                    "sectionListRenderer": {
                      "contents": [{
                        "musicShelfRenderer": {
                          "contents": [{
                            "musicResponsiveListItemRenderer": {
                              "playlistItemData": { "videoId": "t1" },
                              "flexColumns": [
                                { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Track One" }] } } }
                              ],
                              "fixedColumns": [
                                { "musicResponsiveListItemFixedColumnRenderer": { "text": { "runs": [{ "text": "2:30" }] } } }
                              ]
                            }
                          }]
                        }
                      }]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val album = YtmParser.parseAlbum(json.parseToJsonElement(albumRaw).jsonObject, "MPRE1")
        assertNotNull(album)
        assertEquals("Starlight", album!!.title)
        assertEquals("Nova", album.tracks[0].artist)
        assertEquals(150, album.tracks[0].durationSec)

        val radioRaw = """
            {
              "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                  "tabbedRenderer": {
                    "watchNextTabbedResultsRenderer": {
                      "tabs": [{
                        "tabRenderer": {
                          "content": {
                            "musicQueueRenderer": {
                              "content": {
                                "playlistPanelRenderer": {
                                  "contents": [
                                    {
                                      "playlistPanelVideoWrapperRenderer": {
                                        "primaryRenderer": {
                                          "playlistPanelVideoRenderer": {
                                            "videoId": "r1",
                                            "title": { "runs": [{ "text": "Radio One" }] },
                                            "longBylineText": { "runs": [{ "text": "Singer" }] },
                                            "lengthText": { "runs": [{ "text": "3:00" }] }
                                          }
                                        }
                                      }
                                    }
                                  ]
                                }
                              }
                            }
                          }
                        }
                      }]
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val radio = YtmParser.parseRadio(json.parseToJsonElement(radioRaw).jsonObject)
        assertEquals(1, radio.size)
        assertEquals("r1", radio[0].id)
        assertEquals(180, radio[0].durationSec)
    }

    @Test
    fun pickAudioStream_prefersOriginalAudioAndOpusWithHlsFallback() {
        val originalBytes = byteArrayOf(0x05) + "acont".toByteArray() + byteArrayOf(0x12, 0x08) + "original".toByteArray()
        val dubbedBytes = byteArrayOf(0x05) + "acont".toByteArray() + byteArrayOf(0x12, 0x06) + "dubbed".toByteArray()
        val origTag = Base64.getUrlEncoder().withoutPadding().encodeToString(originalBytes)
        val dubTag = Base64.getUrlEncoder().withoutPadding().encodeToString(dubbedBytes)

        val playerRaw = """
            {
              "playabilityStatus": { "status": "OK" },
              "streamingData": {
                "hlsManifestUrl": "https://manifest.googlevideo.com/hls/playlist",
                "adaptiveFormats": [
                  { "itag": 140, "url": "https://cdn/140.m4a", "approxDurationMs": "200000" },
                  { "itag": 251, "xtags": "$dubTag", "url": "https://cdn/251_dub.webm", "approxDurationMs": "200000" },
                  { "itag": 251, "xtags": "$origTag", "url": "https://cdn/251_orig.webm", "approxDurationMs": "201000" }
                ]
              }
            }
        """.trimIndent()

        val stream = YtmParser.pickAudioStream(json.parseToJsonElement(playerRaw).jsonObject, "UA")
        assertNotNull(stream)
        assertEquals("https://cdn/251_orig.webm", stream!!.url)
        assertEquals("https://manifest.googlevideo.com/hls/playlist", stream.fallbackHlsUrl)
        assertFalse(stream.isHls)
        assertEquals(201000L, stream.durationMs)

        val hlsOnlyRaw = """
            {
              "playabilityStatus": { "status": "OK" },
              "streamingData": {
                "hlsManifestUrl": "https://manifest.googlevideo.com/hls/only",
                "adaptiveFormats": []
              }
            }
        """.trimIndent()
        val hlsStream = YtmParser.pickAudioStream(json.parseToJsonElement(hlsOnlyRaw).jsonObject, "UA")
        assertNotNull(hlsStream)
        assertTrue(hlsStream!!.isHls)
        assertEquals("https://manifest.googlevideo.com/hls/only", hlsStream.url)

        val unplayable = """{ "playabilityStatus": { "status": "LOGIN_REQUIRED" } }"""
        assertNull(YtmParser.pickAudioStream(json.parseToJsonElement(unplayable).jsonObject, "UA"))
    }

    @Test
    fun parseArtist_extractsSubscribersAndMonthlyAudience() {
        val artistRaw = """
            {
              "header": {
                "musicImmersiveHeaderRenderer": {
                  "title": { "runs": [{ "text": "Arijit Singh" }] },
                  "description": { "runs": [{ "text": "Indian playback singer." }] },
                  "monthlyListenerCount": { "runs": [{ "text": "52.3M monthly audience" }] },
                  "subscriptionButton": {
                    "subscribeButtonRenderer": {
                      "subscriberCountText": { "runs": [{ "text": "12.4M subscribers" }] }
                    }
                  },
                  "thumbnail": {
                    "musicThumbnailRenderer": {
                      "thumbnail": { "thumbnails": [{ "url": "https://img/artist.jpg" }] }
                    }
                  }
                }
              },
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": []
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val artist = YtmParser.parseArtist(json.parseToJsonElement(artistRaw).jsonObject, "UC_TEST")
        assertNotNull(artist)
        assertEquals("Arijit Singh", artist!!.name)
        assertEquals("12.4M subscribers", artist.subscribersText)
        assertEquals("52.3M monthly audience", artist.monthlyAudienceText)
        assertEquals("Indian playback singer.", artist.description)
    }

    @Test
    fun parseSearch_skipsLocalizedPlayCountsAsArtist() {
        val raw = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicShelfRenderer": {
                              "contents": [{
                                "musicResponsiveListItemRenderer": {
                                  "playlistItemData": { "videoId": "play1" },
                                  "flexColumns": [
                                    { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Hit Track" }] } } },
                                    { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [
                                      { "text": "Artist B" },
                                      { "text": " • " },
                                      { "text": "3.7bn plays" },
                                      { "text": " • " },
                                      { "text": "4:05" }
                                    ] } } }
                                  ]
                                }
                              },
                              {
                                "musicResponsiveListItemRenderer": {
                                  "playlistItemData": { "videoId": "play2" },
                                  "flexColumns": [
                                    { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Solo Track" }] } } },
                                    { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [
                                      { "text": "10m plays" },
                                      { "text": " • " },
                                      { "text": "2:15" }
                                    ] } } }
                                  ]
                                }
                              }]
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val res = YtmParser.parseSearch(json.parseToJsonElement(raw).jsonObject, SearchFilter.SONGS)
        assertEquals(2, res.tracks.size)
        assertEquals("Artist B", res.tracks[0].artist)
        assertEquals(245, res.tracks[0].durationSec)
        assertTrue(!res.tracks[1].artist.contains("plays", ignoreCase = true))
    }

    @Test
    fun parseSearch_skipsGreyedOutUnavailableRows() {
        val raw = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicShelfRenderer": {
                              "contents": [
                                {
                                  "musicResponsiveListItemRenderer": {
                                    "playlistItemData": { "videoId": "ok1" },
                                    "flexColumns": [
                                      { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Playable Song" }] } } },
                                      { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Artist A" }] } } }
                                    ]
                                  }
                                },
                                {
                                  "musicResponsiveListItemRenderer": {
                                    "musicItemRendererDisplayPolicy": "MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT",
                                    "playlistItemData": { "videoId": "hidden1" },
                                    "flexColumns": [
                                      { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Hidden Video" }] } } },
                                      { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Artist B" }] } } }
                                    ]
                                  }
                                }
                              ]
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val res = YtmParser.parseSearch(json.parseToJsonElement(raw).jsonObject, SearchFilter.SONGS)
        assertEquals(1, res.tracks.size)
        assertEquals("ok1", res.tracks[0].id)
    }
}
