package com.f1tracker.data.api

import com.f1tracker.data.models.MotorsportRssFeed
import retrofit2.http.GET

/**
 * Official formula1.com RSS feed. The feed follows RSS 2.0 and is parsed with the same models as
 * the Motorsport.com feed. Items carry no publication date and no image.
 */
interface Formula1RssApiService {
    @GET("en/latest/all.xml")
    suspend fun getLatest(): MotorsportRssFeed
}
