package org.glimpse.app

import org.glimpse.feature.search.ReverseImageUploader
import org.glimpse.feature.searchupload.HttpReverseImageUploader

fun createReverseImageUploader(): ReverseImageUploader = HttpReverseImageUploader()
