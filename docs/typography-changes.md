# Typography changes (Instagram scale, every screen)

Font: Roboto 3 everywhere (Instagram Android UI font). Weights used like Instagram: regular, semibold, bold.

## Rules

| Before | After |
|---|---|
| below 13sp (6 to 12.5sp) | 12sp |
| 13 to 15.9sp | 14sp |
| 16 to 17.9sp | 16sp |
| 18 to 21.9sp | 20sp |
| 22 to 25.9sp | 24sp |
| 26sp and up (big numbers, emoji) | unchanged |
| dp / sdp / ssp text sizes | converted to sp with the same rule |
| Light, Medium weight | Regular |
| Buttons in Light/Regular/Medium | SemiBold |
| SemiBold, Bold | unchanged |

Kept: emoji text, tiny notification dots/badges (10sp and below with dot/badge/unread id), Story/Clip text-tool font choices, canvas-drawn text.

## Size changes per file

| File | Changes |
|---|---|
| activity_incoming_audio_call.xml | 22sp->24sp x1 |
| activity_outgoing_audio_call.xml | 22sp->24sp x1 |
| activity_outgoing_video_call.xml | 13sp->14sp x1, 17sp->16sp x1, 18sp->20sp x1 |
| activity_play_status.xml | 13sp->14sp x1 |
| activity_recharge_coins.xml | 15sp->14sp x2, 22sp->24sp x1 |
| activity_single_video_call.xml | 13sp->14sp x1, 17sp->16sp x1, 18sp->20sp x1 |
| activity_upload_preview.xml | 15sp->14sp x2, 17sp->16sp x1, 22sp->24sp x1 |
| activity_verify_intro.xml | @dimen/_12ssp->14sp x1, @dimen/_15ssp->20sp x1 |
| adapter_block_flag.xml | 17sp->16sp x1 |
| adapter_chat_list.xml | 10sp->12sp x1, 11sp->12sp x1, 13sp->14sp x2 |
| adapter_chat_more_options.xml | 18sp->20sp x1 |
| adapter_chat_other_audio.xml | 15sp->14sp x1, 9sp->12sp x1, @dimen/_10sdp->14sp x1 |
| adapter_coins_type.xml | 13sp->14sp x1 |
| adapter_comments.xml | 10sp->12sp x1, 11sp->12sp x1 |
| adapter_comments_reply.xml | 11sp->12sp x1, 13sp->14sp x1 |
| adapter_edit_profile.xml | 15sp->14sp x2 |
| adapter_faq.xml | 15sp->14sp x1, 17sp->16sp x1 |
| adapter_followers.xml | 11sp->12sp x1, 13sp->14sp x1, 9sp->12sp x1 |
| adapter_home_creators.xml | 10sp->12sp x3, 6sp->12sp x1 |
| adapter_home_genders.xml | 13sp->14sp x1 |
| adapter_list_popup.xml | 18sp->20sp x1 |
| adapter_new_user_posts.xml | 15sp->14sp x1 |
| adapter_notification.xml | 13sp->14sp x1 |
| adapter_predefined_chat.xml | 15sp->14sp x2 |
| adapter_predefined_message_horizontal.xml | 15sp->14sp x1 |
| adapter_recharge_coins.xml | 10sp->12sp x1 |
| adapter_search_list.xml | 13sp->14sp x3 |
| adapter_search_users_fragment.xml | 10sp->12sp x1, 11sp->12sp x1, 13sp->14sp x1, 9sp->12sp x1 |
| adapter_show_media_view_pager.xml | 22sp->24sp x1 |
| adapter_show_profile_details.xml | 13sp->14sp x1 |
| adapter_show_profile_media.xml | 10sp->12sp x1, 11sp->12sp x1 |
| adapter_stories_recycler.xml | 17sp->16sp x1 |
| adapter_wallet_history.xml | 13sp->14sp x3 |
| audio_video_call_popup_menu.xml | 18sp->20sp x2 |
| bottom_sheet_add_edit_link.xml | 11sp->12sp x2, 13sp->14sp x1, 15sp->14sp x2, 18sp->20sp x1 |
| bottom_sheet_block_flag.xml | 18sp->20sp x1, 22sp->24sp x1 |
| bottom_sheet_layout.xml | 11sp->12sp x1, 22sp->24sp x1 |
| bottom_sheet_links.xml | 13sp->14sp x1, 15sp->14sp x2 |
| bottom_sheet_music_picker.xml | 18sp->20sp x1 |
| bottom_sheet_reel_caption.xml | 15sp->14sp x2 |
| bottom_sheet_social_links.xml | 18sp->20sp x1 |
| bottomsheet_cancel_verification.xml | 22sp->24sp x1 |
| bottomsheet_verify_info.xml | 22sp->24sp x1 |
| chat_calling.xml | 15sp->14sp x2, 17sp->16sp x1, 9sp->12sp x1 |
| chat_coin.xml | 15sp->14sp x2, 17sp->16sp x1, 9sp->12sp x1 |
| chat_list_view_pager_adapter.xml | 22sp->24sp x1 |
| chat_media_left.xml | 15sp->14sp x1, 9sp->12sp x1 |
| chat_media_right.xml | 15sp->14sp x1, 9sp->12sp x1 |
| chatitemleft.xml | 15sp->14sp x1, 9sp->12sp x1 |
| chatitemright.xml | 15sp->14sp x1, 9sp->12sp x1 |
| custom_popup_menu_item.xml | 13sp->14sp x1 |
| dialog_block_report_user.xml | 15sp->14sp x3, 18sp->20sp x1 |
| dialog_cover_source_chooser.xml | 13sp->14sp x1, 15sp->14sp x2, 18sp->20sp x1 |
| dialog_custom_alert.xml | 18sp->20sp x6 |
| dialog_delete_story.xml | 15sp->14sp x2 |
| dialog_fullscreen_text.xml | 15sp->14sp x1 |
| dialog_headline_caption.xml | 15sp->14sp x2, 18sp->20sp x1 |
| dialog_post_video_edit.xml | 13sp->14sp x1 |
| dialog_profile_field_editor.xml | 13sp->14sp x3, 15sp->14sp x1, 22sp->24sp x1 |
| dialog_remove_account_snapchat.xml | 15sp->14sp x1, 18sp->20sp x1 |
| dialog_story_share.xml | 18sp->20sp x1 |
| dialog_thought_composer.xml | 13sp->14sp x1, 15sp->14sp x1, 17sp->16sp x1 |
| dialog_unfollow_user.xml | 13sp->14sp x1, 15sp->14sp x2, 17sp->16sp x1 |
| dialog_withdraw_success.xml | 13sp->14sp x1, 15sp->14sp x2, 22sp->24sp x1 |
| file_picker_for_status.xml | 13sp->14sp x2, 18sp->20sp x1 |
| file_picker_for_status_item.xml | 10sp->12sp x2, 11sp->12sp x1 |
| fragment_add_country.xml | @dimen/dp_16->16sp x1, @dimen/dp_18->20sp x1, @dimen/dp_24->24sp x1 |
| fragment_add_details.xml | 22sp->24sp x1, @dimen/dp_16->16sp x1, @dimen/dp_18->20sp x1, @dimen/dp_24->24sp x1 |
| fragment_add_phone_number.xml | 22sp->24sp x1 |
| fragment_add_reel.xml | 11sp->12sp x6, 13sp->14sp x15, 15sp->14sp x5, 18sp->20sp x2, 22sp->24sp x1 |
| fragment_add_your_photo.xml | 18sp->20sp x1, 22sp->24sp x1 |
| fragment_become_creator_status.xml | 18sp->20sp x2, 22sp->24sp x1, 25sp->24sp x1 |
| fragment_benifits_of_creaters.xml | 18sp->20sp x4, 22sp->24sp x1, @dimen/_10ssp->14sp x1, @dimen/_18ssp->24sp x1 |
| fragment_blocked_user.xml | 22dp->24sp x1 |
| fragment_call_type_bottom_sheet.xml | 18sp->20sp x6 |
| fragment_capture_video.xml | 18sp->20sp x2 |
| fragment_change_password.xml | 22sp->24sp x1, @dimen/dp_14->14sp x1, @dimen/dp_16->16sp x1 |
| fragment_chat.xml | 11sp->12sp x1, 13sp->14sp x3, 15sp->14sp x1, 18sp->20sp x1 |
| fragment_chat_ad_detail.xml | 15sp->14sp x3, 18sp->20sp x3, 22sp->24sp x1 |
| fragment_chat_list.xml | 13sp->14sp x3, 18sp->20sp x2, 22sp->24sp x1 |
| fragment_contact_us.xml | 15sp->14sp x2, 18sp->20sp x1, 22sp->24sp x1 |
| fragment_delete_confirmation.xml | 15sp->14sp x1, 22sp->24sp x1 |
| fragment_edit_profile.xml | 18sp->20sp x2, 22sp->24sp x1 |
| fragment_edit_profile_new.xml | 13sp->14sp x11, 15sp->14sp x1, 22sp->24sp x1 |
| fragment_faq.xml | 22sp->24sp x1 |
| fragment_followers.xml | 22sp->24sp x2 |
| fragment_forgot_password.xml | 22sp->24sp x1, @dimen/dp_16->16sp x1, @dimen/dp_24->24sp x1 |
| fragment_get_started.xml | 15sp->14sp x4 |
| fragment_home.xml | 15sp->14sp x1 |
| fragment_home_new.xml | 15sp->14sp x1 |
| fragment_info.xml | 22sp->24sp x1 |
| fragment_logout_dialog.xml | 15sp->14sp x3, 18sp->20sp x1 |
| fragment_new_password.xml | @dimen/dp_16->16sp x1, @dimen/dp_24->24sp x1 |
| fragment_new_post_picker.xml | 13sp->14sp x5, 15sp->14sp x1 |
| fragment_notification.xml | 22sp->24sp x2 |
| fragment_notification_setting.xml | 22sp->24sp x1 |
| fragment_open_image.xml | 22sp->24sp x2 |
| fragment_otp.xml | 22sp->24sp x1, @dimen/dp_12->12sp x1, @dimen/dp_16->16sp x2, @dimen/dp_20->20sp x1, @dimen/dp_24->24sp x1 |
| fragment_phone_otp.xml | 22sp->24sp x1 |
| fragment_predefined_chat.xml | 13sp->14sp x1, 18sp->20sp x1 |
| fragment_profile_setting.xml | 11sp->12sp x1, 13sp->14sp x2, 18sp->20sp x1, 22sp->24sp x1 |
| fragment_rate_us.xml | 15sp->14sp x1, 18sp->20sp x1, 22sp->24sp x1 |
| fragment_recharge_coins.xml | 22sp->24sp x1 |
| fragment_reels.xml | 15sp->14sp x2 |
| fragment_registration.xml | 13sp->14sp x2, 18sp->20sp x1 |
| fragment_search.xml | 13sp->14sp x1 |
| fragment_search_filter_bottom_sheet.xml | 15sp->14sp x2, 18sp->20sp x1 |
| fragment_search_new.xml | 13sp->14sp x1 |
| fragment_second_story.xml | 10sp->12sp x2 |
| fragment_select_interest.xml | @dimen/dp_16->16sp x1, @dimen/dp_24->24sp x1 |
| fragment_send_coins_bottom_sheet.xml | 18sp->20sp x1 |
| fragment_signin.xml | @dimen/dp_14->14sp x3, @dimen/dp_16->16sp x1, @dimen/dp_18->20sp x1, @dimen/dp_24->24sp x1 |
| fragment_story.xml | 10sp->12sp x2 |
| fragment_terms_conditions.xml | @dimen/dp_24->24sp x1 |
| fragment_upload_status.xml | 15sp->14sp x1, 18sp->20sp x2, 22sp->24sp x1 |
| fragment_verification_status.xml | 18sp->20sp x1, 22sp->24sp x1 |
| fragment_view_ads.xml | 22sp->24sp x2 |
| fragment_withdraw_coins.xml | 11sp->12sp x1, 13sp->14sp x9, 18sp->20sp x1 |
| image_video_converter.xml | 13sp->14sp x10, 15sp->14sp x9, 16dp->16sp x1 |
| image_video_converter1.xml | 15sp->14sp x1 |
| ios_bottom_sheet.xml | 18sp->20sp x3 |
| item_account_carousel_card.xml | 9sp->12sp x1 |
| item_benifits.xml | 18sp->20sp x1 |
| item_blocked_users.xml | 11sp->12sp x1, 13sp->14sp x1, 9sp->12sp x1 |
| item_choose_feed.xml | 9.5sp->12sp x2 |
| item_filter.xml | 11sp->12sp x1 |
| item_font_picker.xml | 15sp->14sp x1 |
| item_liked_user.xml | 10sp->12sp x2 |
| item_new_post_picker_media.xml | 11sp->12sp x2 |
| item_post_caption_media.xml | 13sp->14sp x1 |
| item_profile_link.xml | 15sp->14sp x1 |
| layout_popup_menu.xml | 15sp->14sp x1 |
| list_item_city.xml | @dimen/dp_16->16sp x1 |
| list_item_creator.xml | 10sp->12sp x3, 8sp->12sp x1 |
| list_item_interest.xml | @dimen/dp_16->16sp x1 |
| long_toast.xml | 15sp->14sp x1 |
| new_story_item.xml | 10sp->12sp x2 |
| pop_up_edit_cover.xml | 13sp->14sp x1, 15sp->14sp x2 |
| pop_up_post_caption.xml | 13sp->14sp x1, 15sp->14sp x2 |
| pop_up_progress_percentage.xml | @dimen/dp_16->16sp x1 |
| pop_up_story_caption.xml | 13sp->14sp x2, 15sp->14sp x2 |
| pop_up_story_caption_editor.xml | 13sp->14sp x1, 22sp->24sp x1 |
| pop_up_video_converting_percentage.xml | @dimen/dp_16->16sp x1 |
| popup_chat_side_options.xml | 18sp->20sp x2 |
| popup_choose_feed.xml | 10.5sp->12sp x1 |
| popup_upload_menu.xml | 12.5sp->12sp x4, 15sp->14sp x4 |
| popup_yes_no.xml | 15sp->14sp x3, 18sp->20sp x1 |
| screen_profile_add_link.xml | 15sp->14sp x1, 22sp->24sp x1 |
| screen_profile_links.xml | 22sp->24sp x1 |
| sheet_feed_user_options.xml | 13sp->14sp x1, 17sp->16sp x1 |
| sheet_more_text.xml | 15sp->14sp x1 |
| spinner_dropdown_item_dark.xml | 15sp->14sp x1 |
| spinner_item_dark.xml | 15sp->14sp x1 |
| style.xml | 11sp->12sp x1, 23sp->24sp x1, @dimen/dp_14->14sp x1, @dimen/dp_16->16sp x2 |
