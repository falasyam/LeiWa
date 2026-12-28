package com.falasyam.leiwa.model

data class CameraRecipe(
    val id: String,
    val name: String,
    val look: LeitzLookProfile,
    val iso: Int,
    val shutterDenominator: Int,
    val wbKelvin: Int,
    val grainEnabled: Boolean,
    val vignetteEnabled: Boolean
)

object BuiltInRecipes {
    val defaults = listOf(
        CameraRecipe(
            id = "street_bw",
            name = "Street BW",
            look = LeitzLookProfile.MONOCHROM_HC,
            iso = 800,
            shutterDenominator = 500,
            wbKelvin = 5200,
            grainEnabled = true,
            vignetteEnabled = true
        ),
        CameraRecipe(
            id = "golden_hour",
            name = "Golden Hour",
            look = LeitzLookProfile.VIBRANT,
            iso = 100,
            shutterDenominator = 1000,
            wbKelvin = 6200,
            grainEnabled = false,
            vignetteEnabled = true
        ),
        CameraRecipe(
            id = "night_cine",
            name = "Night Cine",
            look = LeitzLookProfile.CINE_CLASSIC,
            iso = 1600,
            shutterDenominator = 60,
            wbKelvin = 3800,
            grainEnabled = true,
            vignetteEnabled = true
        )
    )
}
