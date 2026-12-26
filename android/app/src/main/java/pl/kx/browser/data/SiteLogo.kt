package pl.kx.browser.data

import androidx.annotation.DrawableRes
import pl.kx.browser.R

/** Wbudowane logotypy stron, które są na ekranie startowym od początku. [scale] powiększa szerokie napisy. */
enum class SiteLogo(@param:DrawableRes val icon: Int, private vararg val hosts: String, val scale: Float = 1f) {
    YOUTUBE(R.drawable.logo_youtube, "youtube.com"),
    GOOGLE(R.drawable.logo_google, "google.com", "google.pl"),
    GITHUB(R.drawable.logo_github, "github.com"),
    WIKIPEDIA(R.drawable.logo_wikipedia, "wikipedia.org", "pl.wikipedia.org", "en.wikipedia.org"),
    ALLEGRO(R.drawable.logo_allegro, "allegro.pl", scale = 1.4f),
    FILMWEB(R.drawable.logo_filmweb, "filmweb.pl"),
    FACEBOOK(R.drawable.logo_facebook, "facebook.com"),
    REDDIT(R.drawable.logo_reddit, "reddit.com");

    companion object {
        /** Tylko dokładny adres serwisu: np. mail.google.com ma własną ikonę. */
        fun of(url: String): SiteLogo? {
            val name = UrlInput.displayHost(url).lowercase().removePrefix("m.")
            return entries.firstOrNull { name in it.hosts }
        }
    }
}
