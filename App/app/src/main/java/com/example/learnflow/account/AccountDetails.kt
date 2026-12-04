
package com.example.learnflow.account

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.learnflow.R
import com.example.learnflow.data.model.EditProfile
import com.example.learnflow.data.model.Request
import com.example.learnflow.data.remote.RetrofitClient
import com.example.learnflow.data.repository.AccoundRepository
import com.example.learnflow.signup.Login
import com.example.learnflow.update.AppUpdater
import kotlinx.coroutines.launch

class AccountDetails : AppCompatActivity() {

    private var accountRepository = AccoundRepository(RetrofitClient.api);
    private var glowAnimator: ObjectAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_account_details)
        window.statusBarColor = android.graphics.Color.rgb(8, 11, 20)
        window.navigationBarColor = android.graphics.Color.rgb(8, 11, 20)

        val name = intent.getStringExtra("name") ?: "X"
        val email = intent.getStringExtra("email") ?: ""
        val userId = intent.getStringExtra("userId")?:""


        val rowEditProfile = findViewById<LinearLayout>(R.id.rowEditProfile)
        val rowChangePassword = findViewById<LinearLayout>(R.id.rowChangePassword)
        val layoutEditProfile = findViewById<LinearLayout>(R.id.layoutEditProfile)
        val layoutChangePassword = findViewById<LinearLayout>(R.id.layoutChangePassword)
        val etEditName = findViewById<EditText>(R.id.etEditName)
        val btnBack = findViewById<TextView>(R.id.btnBack);
        val etNewPassword = findViewById<EditText>(R.id.etNewPassword)
        val etConfirmPassword = findViewById<EditText>(R.id.etConfirmPassword)
        val btnUpdateProfile = findViewById<Button>(R.id.btnUpdateProfile)
        val btnUpdatePassword = findViewById<Button>(R.id.btnUpdatePassword)
        val rowLogout = findViewById<LinearLayout>(R.id.rowLogout);
        val layoutProfileLoader = findViewById<View>(R.id.layoutProfileLoader)
        val tvAccountName = findViewById<TextView>(R.id.tvAccountName);
        val tvName = findViewById<TextView>(R.id.tvName);
        val tvEmail = findViewById<TextView>(R.id.tvEmail);


        tvAccountName.text = name;
        tvName.text = name;
        tvEmail.text = email;

        btnBack.setOnClickListener{
            finish();
        }

        rowEditProfile.setOnClickListener {
            layoutChangePassword.visibility = View.GONE
            layoutEditProfile.visibility =
                if (layoutEditProfile.visibility == View.VISIBLE)
                    View.GONE
                else
                    View.VISIBLE
        }

        rowChangePassword.setOnClickListener {
            layoutEditProfile.visibility = View.GONE
            layoutChangePassword.visibility =
                if (layoutChangePassword.visibility == View.VISIBLE)
                    View.GONE
                else
                    View.VISIBLE
        }

        rowLogout.setOnClickListener {

            AlertDialog.Builder(this)
                .setTitle("Logout")
                .setMessage("Are you sure you want to logout from LearnFlow?")
                .setPositiveButton("Logout") { dialog, _ ->

                    lifecycleScope.launch{
                        layoutProfileLoader.visibility = View.VISIBLE
                        try{
                            var response = accountRepository.logout(Request(userId));

                            if(response.success){
                                Toast.makeText(this@AccountDetails,"Logout successfull",Toast.LENGTH_SHORT).show();
                                val intent = Intent(this@AccountDetails, Login::class.java)
                                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                                        Intent.FLAG_ACTIVITY_CLEAR_TASK
                                startActivity(intent)
                            }else{
                                Toast.makeText(this@AccountDetails,"Logout unsuccessfull please try again",Toast.LENGTH_SHORT).show();
                            }
                        }catch(e:Exception){
                            Toast.makeText(this@AccountDetails,"Server error please try again",Toast.LENGTH_SHORT).show();
                        } finally {
                            layoutProfileLoader.visibility = View.GONE
                        }
                    }
                    dialog.dismiss()
                }
                .setNegativeButton("Cancel") { dialog, _ ->
                    dialog.dismiss()
                }
                .show()
        }



        btnUpdateProfile.setOnClickListener {
            val newName = etEditName.text.toString().trim()
            if (newName.isEmpty()) {
                etEditName.error = "Enter your name"
            } else {
                lifecycleScope.launch{
                    layoutProfileLoader.visibility = View.VISIBLE
                    try{
                        var response = accountRepository.changeName(EditProfile(userId,newName));

                        if(response.success){
                            etEditName.setText("");
                            Toast.makeText(this@AccountDetails, "Name updated ! ,changes may take few minutes to reflect across the app", Toast.LENGTH_LONG).show()
                        }
                    }catch(e:Exception){
                        Toast.makeText(this@AccountDetails,"Server is not responding please try again later",Toast.LENGTH_SHORT).show();
                    } finally {
                        layoutProfileLoader.visibility = View.GONE
                    }

                }
            }
        }

        btnUpdatePassword.setOnClickListener {
            val newPassword = etNewPassword.text.toString()
            val confirmPassword = etConfirmPassword.text.toString()

            when {
                newPassword.isEmpty() -> {
                    etNewPassword.error = "Enter new password"
                }

                newPassword.length < 8 -> {
                    etNewPassword.error = "Minimum 8 characters required"
                }

                !newPassword.any { it.isUpperCase() } -> {
                    etNewPassword.error = "At least one uppercase letter required"
                }

                !newPassword.any { it.isLowerCase() } -> {
                    etNewPassword.error = "At least one lowercase letter required"
                }

                !newPassword.any { it.isDigit() } -> {
                    etNewPassword.error = "At least one number required"
                }

                !newPassword.any { !it.isLetterOrDigit() } -> {
                    etNewPassword.error = "At least one special character required"
                }

                confirmPassword.isEmpty() -> {
                    etConfirmPassword.error = "Confirm your password"
                }

                newPassword != confirmPassword -> {
                    etConfirmPassword.error = "Passwords do not match"
                }

                else -> {
                    lifecycleScope.launch{
                        layoutProfileLoader.visibility = View.VISIBLE
                        try{
                            var response = accountRepository.changeName(EditProfile(userId,newPassword.toString()));
                            if(response.success){
                                Toast.makeText(this@AccountDetails,"Name updated ! ,changes may take few minutes to reflect across the app",Toast.LENGTH_SHORT).show();
                                etNewPassword.setText("");
                                etConfirmPassword.setText("");
                            }
                        }catch(e:Exception){
                            Toast.makeText(this@AccountDetails,"Server is not responding please try again later",Toast.LENGTH_SHORT).show();
                        } finally {
                            layoutProfileLoader.visibility = View.GONE
                        }

                    }
                }
            }



        }


        val content = findViewById<View>(R.id.accountContent)
        val avatar = findViewById<ImageView>(R.id.imgAvatar)
        glowAnimator = ObjectAnimator.ofFloat(avatar, View.SCALE_X, 1f, 1.045f, 1f).apply {
            duration = 2200
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            start()
        }
        ObjectAnimator.ofFloat(avatar, View.SCALE_Y, 1f, 1.045f, 1f).apply {
            duration = 2200
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            start()
        }
    }

    override fun onDestroy() {
        glowAnimator?.cancel()
        super.onDestroy()
    }
}
