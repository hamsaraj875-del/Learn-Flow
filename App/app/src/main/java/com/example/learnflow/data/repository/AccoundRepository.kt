package com.example.learnflow.data.repository

import com.example.learnflow.data.model.EditProfile
import com.example.learnflow.data.model.Request
import com.example.learnflow.data.model.Response
import com.example.learnflow.data.remote.LearnFlowApi

class AccoundRepository(
    private val api: LearnFlowApi
){

    suspend fun logout(request: Request): Response {
        return api.logout(request)
    }

    suspend fun changeName(request: EditProfile):Response{
        return api.changeName(request);
    }

    suspend fun changePassword(request:EditProfile):Response{
        return api.changePassword(request);
    }
}