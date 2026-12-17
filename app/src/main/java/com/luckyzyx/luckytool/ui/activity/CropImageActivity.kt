package com.luckyzyx.luckytool.ui.activity

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.MenuProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.lifecycle.Lifecycle
import com.canhub.cropper.CropImage
import com.canhub.cropper.CropImageOptions
import com.canhub.cropper.CropImageView
import com.canhub.cropper.CropImageView.CropResult
import com.canhub.cropper.CropImageView.OnCropImageCompleteListener
import com.canhub.cropper.CropImageView.OnSetImageUriCompleteListener
import com.canhub.cropper.R
import com.canhub.cropper.parcelable
import com.luckyzyx.luckytool.utils.ThemeUtils
import com.luckyzyx.luckytool.R as LuckyToolR

/**
 * 图片裁剪页：承接外部裁剪请求（源图 URI、裁剪选项与回传 key），
 * 展示可旋转/翻转的裁剪视图，并把裁剪结果或错误通过 Activity Result 回传给调用方。
 */
class CropImageActivity : AppCompatActivity(), MenuProvider,
    OnSetImageUriCompleteListener, OnCropImageCompleteListener {

    /** 裁剪视图；未找到时为 null，所有操作按空安全跳过。 */
    private var cropImageView: CropImageView? = null

    /** 待裁剪源图 URI；为空时先拉起系统图库选图。 */
    private var cropImageUri: Uri? = null

    /** 调用方传入的裁剪选项（旋转、翻转、输出格式等），缺省使用默认值。 */
    private lateinit var cropImageOptions: CropImageOptions

    /** 回传结果时原样附带的调用方标识。 */
    private lateinit var key: String

    /** 图库选图结果回调：选中则设置源图并异步加载，取消则结束页面。 */
    private val pickImageGallery =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            onPickImageResult(uri)
        }

    /** 初始化主题与窗口边距，恢复裁剪参数，并按源图是否存在拉起选图或异步加载。 */
    public override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeUtils.initTheme(this)
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false

        setContentView(LuckyToolR.layout.activity_crop_image)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, systemBars.top, 0, 0)
            insets
        }

        addMenuProvider(this, this, Lifecycle.State.RESUMED)

        val toolbar = findViewById<Toolbar>(LuckyToolR.id.toolbar)
        setSupportActionBar(toolbar)

        cropImageView = findViewById(LuckyToolR.id.cropImageView)

        val bundle = intent.getBundleExtra(CropImage.CROP_IMAGE_EXTRA_BUNDLE)
        key = bundle?.getString("key") ?: ""
        cropImageUri = bundle?.parcelable(CropImage.CROP_IMAGE_EXTRA_SOURCE)
        cropImageOptions =
            bundle?.parcelable(CropImage.CROP_IMAGE_EXTRA_OPTIONS) ?: CropImageOptions()

        supportActionBar?.apply {
            title = cropImageOptions.activityTitle.ifEmpty { "" }
            setDisplayHomeAsUpEnabled(true)
        }
        toolbar.setNavigationOnClickListener {
            setResultCancel()
            onBackPressedDispatcher.onBackPressed()
        }

        if (cropImageUri == null || cropImageUri == Uri.EMPTY) {
            pickImageGallery.launch("image/*")
        } else {
            cropImageView?.setImageUriAsync(cropImageUri)
        }
    }

    /** 进入前台时注册源图加载与裁剪完成监听。 */
    public override fun onStart() {
        super.onStart()
        cropImageView?.setOnSetImageUriCompleteListener(this)
        cropImageView?.setOnCropImageCompleteListener(this)
    }

    /** 离开前台时注销监听，避免视图继续持有当前页面引用。 */
    public override fun onStop() {
        super.onStop()
        cropImageView?.setOnSetImageUriCompleteListener(null)
        cropImageView?.setOnCropImageCompleteListener(null)
    }

    /** 按裁剪选项生成顶栏菜单：移除被禁用的旋转/翻转项，夜间模式把图标染白。 */
    override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
        // 跳过编辑时直接裁剪，不提供任何菜单项
        if (cropImageOptions.skipEditing) return
        menuInflater.inflate(R.menu.crop_image_menu, menu)

        if (!cropImageOptions.allowRotation) {
            menu.removeItem(R.id.ic_rotate_left_24)
            menu.removeItem(R.id.ic_rotate_right_24)
        } else if (cropImageOptions.allowCounterRotation) {
            menu.findItem(R.id.ic_rotate_left_24).isVisible = true
        }

        if (!cropImageOptions.allowFlipping) menu.removeItem(R.id.ic_flip_24)

        menu.children.forEachIndexed { _, menuItem ->
            if (ThemeUtils.isNightMode(resources.configuration)) {
                menuItem.iconTintList = ColorStateList.valueOf(Color.WHITE)
            }
        }
    }

    /** 分发菜单动作：裁剪、左右旋转、水平/垂直翻转，其余交回父类处理。 */
    override fun onMenuItemSelected(item: MenuItem) = when (item.itemId) {
        R.id.crop_image_menu_crop -> {
            cropImage()
            true
        }

        R.id.ic_rotate_left_24 -> {
            rotateImage(-cropImageOptions.rotationDegrees)
            true
        }

        R.id.ic_rotate_right_24 -> {
            rotateImage(cropImageOptions.rotationDegrees)
            true
        }

        R.id.ic_flip_24_horizontally -> {
            cropImageView?.flipImageHorizontally()
            true
        }

        R.id.ic_flip_24_vertically -> {
            cropImageView?.flipImageVertically()
            true
        }

        else -> super.onOptionsItemSelected(item)
    }

    /** 源图加载完成：应用初始裁剪框与旋转角，跳过编辑时直接裁剪；失败则回传错误。 */
    override fun onSetImageUriComplete(view: CropImageView, uri: Uri, error: Exception?) {
        if (error == null) {
            if (cropImageOptions.initialCropWindowRectangle != null) {
                cropImageView?.cropRect = cropImageOptions.initialCropWindowRectangle
            }

            if (cropImageOptions.initialRotation > 0) {
                cropImageView?.rotatedDegrees = cropImageOptions.initialRotation
            }

            if (cropImageOptions.skipEditing) cropImage()
        } else {
            setResult(null, error, 1)
        }
    }

    /** 裁剪完成：把结果 URI、错误与采样率回传并结束页面。 */
    override fun onCropImageComplete(view: CropImageView, result: CropResult) {
        setResult(result.uriContent, result.error, result.sampleSize)
    }

    /** 处理图库选图结果：取消则回传取消，选中则设置源图并异步加载。 */
    private fun onPickImageResult(resultUri: Uri?) {
        when (resultUri) {
            null -> setResultCancel()
            else -> {
                cropImageUri = resultUri
                cropImageView?.setImageUriAsync(cropImageUri)
            }
        }
    }

    /** 执行裁剪并保存到输出 URI；noOutputImage 时直接回传成功结果。 */
    private fun cropImage() {
        if (cropImageOptions.noOutputImage) {
            setResult(null, null, 1)
        } else {
            cropImageView?.croppedImageAsync(
                saveCompressFormat = cropImageOptions.outputCompressFormat,
                saveCompressQuality = cropImageOptions.outputCompressQuality,
                reqWidth = cropImageOptions.outputRequestWidth,
                reqHeight = cropImageOptions.outputRequestHeight,
                options = cropImageOptions.outputRequestSizeOptions,
                customOutputUri = cropImageOptions.customOutputUri,
            )
        }
    }

    /** 按给定角度旋转裁剪视图中的图片（负数表示向左）。 */
    private fun rotateImage(degrees: Int) {
        cropImageView?.rotateImage(degrees)
    }

    /** 回传裁剪结果并结束页面：有错误时使用错误结果码，否则 RESULT_OK。 */
    private fun setResult(uri: Uri?, error: Exception?, sampleSize: Int) {
        setResult(
            error?.let { CropImage.CROP_IMAGE_ACTIVITY_RESULT_ERROR_CODE } ?: RESULT_OK,
            getResultIntent(uri, error, sampleSize),
        )
        finish()
    }

    /** 回传取消结果并结束页面。 */
    private fun setResultCancel() {
        setResult(RESULT_CANCELED)
        finish()
    }

    /** 组装携带返回 key 与裁剪结果（源图、裁剪点、旋转角等）的结果 Intent。 */
    private fun getResultIntent(uri: Uri?, error: Exception?, sampleSize: Int): Intent {
        val result = CropImage.ActivityResult(
            originalUri = cropImageView?.imageUri,
            uriContent = uri,
            error = error,
            cropPoints = cropImageView?.cropPoints,
            cropRect = cropImageView?.cropRect,
            rotation = cropImageView?.rotatedDegrees ?: 0,
            wholeImageRect = cropImageView?.wholeImageRect,
            sampleSize = sampleSize,
        )
        val intent = Intent()
        intent.extras?.let(intent::putExtras)
        intent.putExtra("key", key)
        intent.putExtra(CropImage.CROP_IMAGE_EXTRA_RESULT, result)
        return intent
    }
}